package com.abdoelbanaa.obsidianstudio.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.abdoelbanaa.obsidianstudio.MainActivity
import com.abdoelbanaa.obsidianstudio.ObsidianApplication
import com.abdoelbanaa.obsidianstudio.R
import com.abdoelbanaa.obsidianstudio.core.model.TelemetrySample
import com.abdoelbanaa.obsidianstudio.core.root.BatchTelemetryReader
import kotlinx.coroutines.*

class ObsidianMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val reader = BatchTelemetryReader()
    private var lastAppliedPerAppPkg: String? = null
    private var lastSavedSampleMs: Long = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIF_ID, buildNotification("Obsidian Studio Guard Active"))
        scope.coroutineContext.cancelChildren()
        scope.launch { monitorLoop() }
        return START_STICKY
    }

    private suspend fun monitorLoop() {
        val app = application as ObsidianApplication
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

        while (currentCoroutineContext().isActive) {
            try {
                val cfg = app.preferences.settings.value
                val aiCfg = app.preferences.aiConfig.value
                if (!cfg.monitorServiceEnabled && !cfg.chargeGuardEnabled && !cfg.perAppEnabled && !aiCfg.enabled) {
                    stopSelf()
                    return
                }

                val screenOn = pm.isInteractive
                val snap = reader.sample()
                val now = System.currentTimeMillis()

                // 0. Real-Time Obsidian AI Engine tick (pauses on Screen-Off for zero drain!)
                var aiBanner = ""
                if (aiCfg.enabled && screenOn) {
                    val aiRes = app.aiRuntime.evaluateRealtime(snap, executeDirectives = true)
                    aiBanner = "AI: ${aiRes.winner.titleEn} (${aiRes.confidencePct}%) · "
                }

                // 1. Telemetry logging every 60s when screen on, or 5 min when screen off
                val sampleGap = if (screenOn) 60_000L else 300_000L
                val latestDbTs = maxOf(lastSavedSampleMs, app.database.getLatestTelemetryTimestampMs())
                if ((latestDbTs == 0L || now - latestDbTs >= sampleGap) && (snap.batteryPct > 0 || snap.batteryVoltageMv > 0)) {
                    app.database.insertTelemetrySample(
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
                            charging = snap.batteryStatus.equals("Charging", ignoreCase = true)
                        )
                    )
                    lastSavedSampleMs = now
                } else if (latestDbTs > lastSavedSampleMs) {
                    lastSavedSampleMs = latestDbTs
                }

                // 2. Smart Charge Guard (Stop at chargeStopPct or over-temp, resume below chargeResumePct)
                if (cfg.chargeGuardEnabled && snap.rootGranted) {
                    val overLimit = snap.batteryPct >= cfg.chargeStopPct
                    val overTemp = snap.batteryTempC >= cfg.chargeMaxTempC
                    val belowResume = snap.batteryPct <= cfg.chargeResumePct && snap.batteryTempC <= (cfg.chargeMaxTempC - 2f)
                    if ((overLimit || overTemp) && !snap.chargingSuspended) {
                        app.kernelRepository.setChargeBypass(true)
                    } else if (belowResume && snap.chargingSuspended) {
                        app.kernelRepository.setChargeBypass(false)
                    }
                }

                // 3. Per-App Profile Auto-Switcher
                if (cfg.perAppEnabled && screenOn && usm != null && snap.rootGranted) {
                    val fgPkg = detectForegroundPackage(usm, now)
                    if (fgPkg != null && fgPkg != lastAppliedPerAppPkg) {
                        val rule = app.database.getPerAppRules().firstOrNull { it.enabled && it.packageName == fgPkg }
                        if (rule != null) {
                            app.profileEngine.findById(rule.profileId)?.let { prof ->
                                app.profileEngine.applyProfile(prof)
                            }
                            lastAppliedPerAppPkg = fgPkg
                        }
                    }
                }

                val statusText = "${aiBanner}${snap.littleGov}/${snap.bigGov} · ${snap.batteryPct}% · ${"%.1f".format(snap.batteryTempC)}°C" +
                    if (snap.chargingSuspended) " · Bypass ON" else ""
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIF_ID, buildNotification(statusText))

                val loopDelay = if (screenOn) {
                    if (aiCfg.enabled) 2000L else 4000L
                } else {
                    25_000L
                }
                delay(loopDelay)
            } catch (_: CancellationException) {
                break
            } catch (_: Throwable) {
                delay(10_000L)
            }
        }
    }

    private fun detectForegroundPackage(usm: UsageStatsManager, now: Long): String? {
        return try {
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 15_000L, now)
            stats?.maxByOrNull { it.lastTimeUsed }?.packageName
        } catch (_: Throwable) {
            null
        }
    }

    private fun buildNotification(content: String): Notification {
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, ObsidianApplication.CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_tile_profile)
            .setContentTitle("Obsidian Studio")
            .setContentText(content)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pi)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val NOTIF_ID = 4140
        fun syncState(context: Context, enabled: Boolean) {
            val intent = Intent(context, ObsidianMonitorService::class.java)
            runCatching {
                if (enabled) {
                    context.startForegroundService(intent)
                } else {
                    context.stopService(intent)
                }
            }
        }
    }
}
