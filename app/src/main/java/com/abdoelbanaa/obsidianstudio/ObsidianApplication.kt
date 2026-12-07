package com.abdoelbanaa.obsidianstudio

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.abdoelbanaa.obsidianstudio.core.ai.ObsidianAiRuntime
import com.abdoelbanaa.obsidianstudio.core.data.AppPreferences
import com.abdoelbanaa.obsidianstudio.core.data.ObsidianDatabase
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelRepository
import com.abdoelbanaa.obsidianstudio.core.model.HardwareSnapshot
import com.abdoelbanaa.obsidianstudio.core.model.TelemetrySample
import com.abdoelbanaa.obsidianstudio.core.profiles.ProfileEngine
import com.abdoelbanaa.obsidianstudio.core.reports.ReportGenerator
import com.abdoelbanaa.obsidianstudio.core.root.BatchTelemetryReader
import com.abdoelbanaa.obsidianstudio.core.root.RootShell
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

class ObsidianApplication : Application() {

    lateinit var database: ObsidianDatabase
        private set
    lateinit var preferences: AppPreferences
        private set
    lateinit var kernelRepository: KernelRepository
        private set
    lateinit var telemetryReader: BatchTelemetryReader
        private set
    lateinit var profileEngine: ProfileEngine
        private set
    lateinit var reportGenerator: ReportGenerator
        private set
    lateinit var aiRuntime: ObsidianAiRuntime
        private set

    private val telemetryMutex = Mutex()
    private val _liveSnapshot = MutableStateFlow(HardwareSnapshot())
    val liveSnapshot: StateFlow<HardwareSnapshot> = _liveSnapshot.asStateFlow()

    @Volatile
    private var lastSampleElapsedMs: Long = 0L
    private val optimisticVersion = AtomicLong(0L)

    override fun onCreate() {
        super.onCreate()
        RootShell.configure()
        database = ObsidianDatabase(this)
        preferences = AppPreferences(this)
        kernelRepository = KernelRepository()
        telemetryReader = BatchTelemetryReader()
        profileEngine = ProfileEngine(database, preferences, kernelRepository)
        reportGenerator = ReportGenerator(this, database)
        aiRuntime = ObsidianAiRuntime(this, database, preferences, kernelRepository, profileEngine)
        aiRuntime.reloadLogs()
        createNotificationChannels()
    }

    /**
     * Thread-safe, deduplicated shared telemetry sampler used by both ViewModel and MonitorService
     * so foreground UI and background service never contend on RootShell or skew CPU/net deltas.
     */
    suspend fun sampleTelemetryShared(minAgeMs: Long = 700L): HardwareSnapshot {
        val existing = _liveSnapshot.value
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        if (lastSampleElapsedMs > 0L && nowElapsed - lastSampleElapsedMs < minAgeMs) {
            return existing
        }
        return telemetryMutex.withLock {
            val recheckNow = android.os.SystemClock.elapsedRealtime()
            if (lastSampleElapsedMs > 0L && recheckNow - lastSampleElapsedMs < minAgeMs) {
                return@withLock _liveSnapshot.value
            }
            val startOptVer = optimisticVersion.get()
            val snap = telemetryReader.sample()
            lastSampleElapsedMs = android.os.SystemClock.elapsedRealtime()
            if (optimisticVersion.get() == startOptVer) {
                _liveSnapshot.value = snap
                snap
            } else {
                // User applied an optimistic mutation while this background poll was in flight;
                // keep the optimistic snapshot until the post-write verification refresh runs.
                _liveSnapshot.value
            }
        }
    }

    fun updateSnapshotOptimistic(transform: (HardwareSnapshot) -> HardwareSnapshot) {
        optimisticVersion.incrementAndGet()
        _liveSnapshot.value = transform(_liveSnapshot.value)
    }

    fun recordTelemetrySampleIfDue(snap: HardwareSnapshot, screenOn: Boolean, sampleGapMs: Long) {
        if (snap.batteryPct <= 0 && snap.batteryVoltageMv <= 0) return
        val now = System.currentTimeMillis()
        val latest = database.getLatestTelemetryTimestampMs()
        if (latest == 0L || now - latest >= sampleGapMs) {
            database.insertTelemetrySample(
                TelemetrySample(
                    timestampMs = now,
                    batteryPct = snap.batteryPct,
                    currentMa = snap.batteryCurrentMa,
                    voltageMv = snap.batteryVoltageMv,
                    tempC = snap.batteryTempC,
                    cpuLoadPct = snap.cpuTotalLoadPct,
                    gpuBusyPct = snap.gpuBusyPct,
                    hottestTempC = snap.hottestTempC,
                    screenOn = screenOn,
                    charging = snap.batteryStatus.equals("Charging", ignoreCase = true) ||
                        snap.batteryStatus.equals("Full", ignoreCase = true) ||
                        snap.chargingTruth.usbPresent ||
                        snap.chargingSuspended
                )
            )
        }
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_MONITOR,
                getString(R.string.notif_channel_monitor),
                NotificationManager.IMPORTANCE_LOW
            )
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_BOOT,
                getString(R.string.notif_channel_boot),
                NotificationManager.IMPORTANCE_DEFAULT
            )
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AI_PROMPTS,
                getString(R.string.notif_channel_ai),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                enableVibration(true)
            }
        )
    }

    companion object {
        const val CHANNEL_MONITOR = "obsidian_monitor"
        const val CHANNEL_BOOT = "obsidian_boot"
        const val CHANNEL_AI_PROMPTS = "obsidian_ai_prompts"
    }
}
