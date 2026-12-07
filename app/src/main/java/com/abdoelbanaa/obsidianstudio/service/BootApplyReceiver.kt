package com.abdoelbanaa.obsidianstudio.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.abdoelbanaa.obsidianstudio.ObsidianApplication
import com.abdoelbanaa.obsidianstudio.R
import com.abdoelbanaa.obsidianstudio.core.root.RootShell
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

class BootApplyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ObsidianApplication ?: return
        val action = intent.action ?: return

        if (action == ACTION_CANCEL) {
            cancelled.set(true)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(BOOT_NOTIF_ID)
            return
        }

        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_LOCKED_BOOT_COMPLETED) return

        val cfg = app.preferences.settings.value
        val aiCfg = app.preferences.aiConfig.value
        val vibCfg = app.preferences.vibrationConfig.value
        val dispCfg = app.preferences.displayConfig.value
        val fcCfg = app.preferences.fastChargeConfig.value
        val wlCfg = app.preferences.wakelockConfig.value

        if (cfg.monitorServiceEnabled || cfg.chargeGuardEnabled || cfg.perAppEnabled || aiCfg.enabled) {
            ObsidianMonitorService.syncState(context, true)
        }

        val shouldApplyProfile = cfg.applyOnBoot
        val shouldApplyVibration = vibCfg.hasCustomSaved && vibCfg.applyOnBoot
        val shouldApplyDisplay = dispCfg.hasCustomSaved && dispCfg.applyOnBoot
        val shouldApplyFastCharge = fcCfg.hasCustomSaved && fcCfg.applyOnBoot
        val shouldApplyWakelock = wlCfg.hasCustomSaved && wlCfg.applyOnBoot

        if (!shouldApplyProfile && !shouldApplyVibration && !shouldApplyDisplay && !shouldApplyFastCharge && !shouldApplyWakelock) return

        // Boot-Loop Safety Guard for CPU/kernel profile apply
        var applyProfileSafe = shouldApplyProfile
        if (applyProfileSafe && app.preferences.isBootAttemptPending()) {
            app.preferences.setBootAttemptPending(false)
            app.preferences.update { it.copy(applyOnBoot = false, bootLoopGuardTripped = true) }
            notifyBoot(context, "Boot-Loop Guard Triggered", "Profile Apply-on-Boot disabled automatically for safety.", false)
            applyProfileSafe = false
            if (!shouldApplyVibration && !shouldApplyDisplay && !shouldApplyFastCharge && !shouldApplyWakelock) return
        }

        val pending = goAsync()
        cancelled.set(false)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val delaySec = if (applyProfileSafe) cfg.bootDelaySeconds.coerceIn(5, 60) else 5
                if (applyProfileSafe) {
                    notifyBoot(context, "Obsidian Apply-on-Boot", "Applying settings in ${delaySec}s — tap Cancel to abort.", true)
                }
                delay(delaySec * 1000L)

                if (cancelled.get()) {
                    notifyBoot(context, "Apply-on-Boot Cancelled", "No kernel changes were applied.", false)
                    return@launch
                }

                RootShell.probeRoot(forceReconnect = true)
                val summaryParts = mutableListOf<String>()

                if (shouldApplyVibration) {
                    val vibRes = app.kernelRepository.applyVibrationConfig(
                        config = vibCfg,
                        includeSystem = true,
                        recordAudit = true
                    )
                    if (vibRes.ok) {
                        summaryParts.add("Vibration (${vibRes.hwApplied} hw)")
                    }
                }

                if (shouldApplyDisplay) {
                    val (dispApplied, _) = app.kernelRepository.applyDisplayConfig(dispCfg)
                    if (dispApplied > 0) {
                        summaryParts.add("Display ($dispApplied knobs)")
                    }
                }

                if (shouldApplyFastCharge) {
                    val (fcApplied, _) = app.kernelRepository.applyFastChargeConfig(fcCfg)
                    if (fcApplied > 0) {
                        val modeLabel = when (fcCfg.mode) {
                            2 -> "Turbo"
                            1 -> "Fast"
                            else -> "Stock"
                        }
                        summaryParts.add("FastCharge $modeLabel ($fcApplied)")
                    }
                }

                if (shouldApplyWakelock) {
                    val wlRes = app.kernelRepository.applyFullWakelockPowerConfig(
                        config = wlCfg,
                        includeDoze = true,
                        includeAppRules = true,
                        recordAudit = true
                    )
                    if (wlRes.ok) {
                        summaryParts.add("Wakelock (${wlCfg.blockedWakelocks.size} rules)")
                    }
                }

                if (applyProfileSafe) {
                    app.preferences.setBootAttemptPending(true)
                    val profile = app.profileEngine.findById(cfg.activeProfileId)
                    if (profile != null) {
                        val (applied, _) = app.profileEngine.applyProfile(profile)
                        summaryParts.add("${profile.nameEn} ($applied)")
                    }
                    if (summaryParts.isNotEmpty()) {
                        notifyBoot(context, "Obsidian Settings Applied", summaryParts.joinToString(" · "), false)
                    }
                    // Clear bootloop sentinel after 60s of stable operation
                    delay(60_000L)
                    app.preferences.setBootAttemptPending(false)
                } else if (summaryParts.isNotEmpty()) {
                    notifyBoot(context, "Obsidian Settings Restored", summaryParts.joinToString(" · "), false)
                }
            } catch (_: Throwable) {
            } finally {
                pending.finish()
            }
        }
    }

    private fun notifyBoot(context: Context, title: String, body: String, withCancel: Boolean) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val builder = NotificationCompat.Builder(context, ObsidianApplication.CHANNEL_BOOT)
            .setSmallIcon(R.drawable.ic_tile_profile)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
        if (withCancel) {
            val cancelPi = PendingIntent.getBroadcast(
                context,
                91,
                Intent(context, BootApplyReceiver::class.java).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            builder.addAction(0, "Cancel", cancelPi)
        }
        nm.notify(BOOT_NOTIF_ID, builder.build())
    }

    companion object {
        const val ACTION_CANCEL = "com.abdoelbanaa.obsidianstudio.ACTION_CANCEL_BOOT_APPLY"
        private const val BOOT_NOTIF_ID = 4141
        private val cancelled = AtomicBoolean(false)
    }
}
