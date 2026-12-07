package com.abdoelbanaa.obsidianstudio.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.abdoelbanaa.obsidianstudio.MainActivity
import com.abdoelbanaa.obsidianstudio.ObsidianApplication
import com.abdoelbanaa.obsidianstudio.R
import com.abdoelbanaa.obsidianstudio.core.root.RootShell
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

class ObsidianMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wakeupSignal = Channel<Unit>(Channel.CONFLATED)
    private var lastAppliedPerAppPkg: String? = null
    private var lastVibDriftCheckMs: Long = 0L
    private var lastWlDriftCheckMs: Long = 0L
    private var lastNotifText: String = ""
    private var receiverRegistered: Boolean = false

    private val powerStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            wakeupSignal.trySend(Unit)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                powerStateReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIF_ID, buildNotification("Obsidian Studio Guard Active"))
        scope.coroutineContext.cancelChildren()
        scope.launch { monitorLoop() }
        return START_STICKY
    }

    private fun isDevicePluggedIn(): Boolean {
        val batIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = batIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        return plugged != 0
    }

    private fun updateNotificationIfChanged(text: String) {
        if (text == lastNotifText) return
        lastNotifText = text
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification(text))
    }

    private suspend fun waitInterruptible(delayMs: Long) {
        withTimeoutOrNull(delayMs) {
            wakeupSignal.receive()
        }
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

                // ZERO-DRAIN SCREEN-OFF PATH:
                // Never poll full root telemetry every 25s while the phone is asleep in standby!
                if (!screenOn) {
                    val plugged = isDevicePluggedIn()
                    if (cfg.chargeGuardEnabled && plugged) {
                        if (RootShell.rootGranted.value || RootShell.probeRoot(forceReconnect = false)) {
                            val bat = app.kernelRepository.readQuickBatteryForGuard()
                            if (bat.valid) {
                                val overLimit = bat.pct >= cfg.chargeStopPct
                                val overTemp = bat.tempC >= cfg.chargeMaxTempC
                                val belowResume = bat.pct <= cfg.chargeResumePct && bat.tempC <= (cfg.chargeMaxTempC - 2f)
                                var bypassed = bat.chargingSuspended
                                if ((overLimit || overTemp) && !bypassed) {
                                    if (app.kernelRepository.setChargeBypass(true)) bypassed = true
                                } else if (belowResume && bypassed && !app.aiRuntime.isManagingChargeBypass()) {
                                    if (app.kernelRepository.setChargeBypass(false)) bypassed = false
                                }
                                updateNotificationIfChanged(
                                    "Charge Guard · ${bat.pct}% · ${"%.1f".format(bat.tempC)}°C" +
                                        if (bypassed) " · Bypass ON" else ""
                                )
                            }
                        }
                        waitInterruptible(45_000L)
                    } else if (cfg.monitorServiceEnabled) {
                        // Standby telemetry logging: gentle 15-minute cadence instead of 25s wakeups
                        val snap = app.sampleTelemetryShared(minAgeMs = 60_000L)
                        app.recordTelemetrySampleIfDue(snap, false, 900_000L)
                        updateNotificationIfChanged("Standby Logger · ${snap.batteryPct}% · Deep Sleep ${"%.0f".format(snap.deepSleepPct)}%")
                        waitInterruptible(900_000L)
                    } else {
                        // Pure sleep: zero timers, zero root shells until ACTION_SCREEN_ON or ACTION_POWER_CONNECTED!
                        updateNotificationIfChanged("Obsidian Guard · Sleeping (Zero Drain)")
                        wakeupSignal.receive()
                    }
                    continue
                }

                // SCREEN-ON PATH
                val snap = app.sampleTelemetryShared(minAgeMs = 1500L)
                val now = System.currentTimeMillis()

                // 0. Real-Time Obsidian AI Engine tick
                var aiBanner = ""
                if (aiCfg.enabled) {
                    val aiRes = app.aiRuntime.evaluateRealtime(snap, executeDirectives = true)
                    val boostTag = when {
                        aiRes.currentlyBoostedClass != null -> " [${aiRes.currentlyBoostedClass.titleEn}]"
                        aiRes.nightCoolChargingActive -> " [Cool Chg]"
                        else -> ""
                    }
                    aiBanner = "AI: ${aiRes.winner.titleEn} (${aiRes.confidencePct}%)$boostTag · "
                }

                // 1. Telemetry logging every 60s when screen on
                app.recordTelemetrySampleIfDue(snap, true, 60_000L)

                // 2. Smart Charge Guard (coordinated with AI Bypass ownership so subsystems never fight!)
                if (cfg.chargeGuardEnabled && snap.rootGranted) {
                    val overLimit = snap.batteryPct >= cfg.chargeStopPct
                    val overTemp = snap.batteryTempC >= cfg.chargeMaxTempC
                    val belowResume = snap.batteryPct <= cfg.chargeResumePct && snap.batteryTempC <= (cfg.chargeMaxTempC - 2f)
                    if ((overLimit || overTemp) && !snap.chargingSuspended) {
                        app.kernelRepository.setChargeBypass(true)
                    } else if (belowResume && snap.chargingSuspended && !app.aiRuntime.isManagingChargeBypass()) {
                        app.kernelRepository.setChargeBypass(false)
                    }
                }

                // 3. Per-App Profile Auto-Switcher (yields during AI Thermal Guard emergencies)
                if (cfg.perAppEnabled && usm != null && snap.rootGranted && !app.aiRuntime.isThermalGuardActive()) {
                    val fgPkg = detectForegroundPackage(usm, now)
                    if (fgPkg != null && fgPkg != lastAppliedPerAppPkg) {
                        val rule = app.database.getPerAppRules().firstOrNull { it.enabled && it.packageName == fgPkg }
                        if (rule != null) {
                            app.profileEngine.findById(rule.profileId)?.let { prof ->
                                app.profileEngine.applyProfile(prof)
                                app.aiRuntime.notifyExternalProfileApplied(prof.id)
                            }
                            lastAppliedPerAppPkg = fgPkg
                        }
                    }
                }

                // 4. AW8624 Vibration Drift Auto-Restore (pauses cleanly while AI owns Gaming Haptics)
                val vibCfg = app.preferences.vibrationConfig.value
                if (snap.rootGranted && vibCfg.hasCustomSaved && vibCfg.autoReapplyOnDrift &&
                    !app.aiRuntime.isManagingHaptics() &&
                    now - lastVibDriftCheckMs >= 60_000L
                ) {
                    lastVibDriftCheckMs = now
                    val synced = app.kernelRepository.isVibrationSyncedWithKernel(vibCfg)
                    if (!synced) {
                        app.kernelRepository.applyVibrationConfig(
                            config = vibCfg,
                            includeSystem = false,
                            recordAudit = true
                        )
                    }
                }

                // 5. Wakelock Blocker Drift Auto-Restore (screen-ON only & pauses cleanly while AI manages Wakelock/Idler!)
                val wlCfg = app.preferences.wakelockConfig.value
                if (snap.rootGranted && wlCfg.hasCustomSaved && wlCfg.autoReapplyOnDrift &&
                    !app.aiRuntime.isManagingWakelock() &&
                    now - lastWlDriftCheckMs >= 60_000L
                ) {
                    lastWlDriftCheckMs = now
                    val wlSynced = app.kernelRepository.isWakelockConfigSyncedWithKernel(wlCfg)
                    if (!wlSynced) {
                        app.kernelRepository.applyFullWakelockPowerConfig(
                            config = wlCfg,
                            includeDoze = false,
                            includeAppRules = false,
                            recordAudit = true
                        )
                    }
                }

                val statusText = "${aiBanner}${snap.littleGov}/${snap.bigGov} · ${snap.batteryPct}% · ${"%.1f".format(snap.batteryTempC)}°C" +
                    if (snap.chargingSuspended) " · Bypass ON" else ""
                updateNotificationIfChanged(statusText)

                waitInterruptible(if (aiCfg.enabled) 2500L else 5000L)
            } catch (_: CancellationException) {
                break
            } catch (_: Throwable) {
                waitInterruptible(10_000L)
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
        if (receiverRegistered) {
            runCatching { unregisterReceiver(powerStateReceiver) }
            receiverRegistered = false
        }
        wakeupSignal.close()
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
