package com.abdoelbanaa.obsidianstudio.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.abdoelbanaa.obsidianstudio.ObsidianApplication
import com.abdoelbanaa.obsidianstudio.R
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
        if (cfg.monitorServiceEnabled || cfg.chargeGuardEnabled || cfg.perAppEnabled || aiCfg.enabled) {
            ObsidianMonitorService.syncState(context, true)
        }

        if (!cfg.applyOnBoot) return

        // Boot-Loop Safety Guard: if previous boot attempt never reached 60s stability, abort & disable
        if (app.preferences.isBootAttemptPending()) {
            app.preferences.setBootAttemptPending(false)
            app.preferences.update { it.copy(applyOnBoot = false, bootLoopGuardTripped = true) }
            notifyBoot(context, "Boot-Loop Guard Triggered", "Apply-on-Boot disabled automatically for safety.", false)
            return
        }

        val pending = goAsync()
        cancelled.set(false)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val delaySec = cfg.bootDelaySeconds.coerceIn(5, 60)
                notifyBoot(context, "Obsidian Apply-on-Boot", "Applying profile in ${delaySec}s — tap Cancel to abort.", true)
                delay(delaySec * 1000L)

                if (cancelled.get()) {
                    notifyBoot(context, "Apply-on-Boot Cancelled", "No kernel changes were applied.", false)
                    return@launch
                }

                app.preferences.setBootAttemptPending(true)
                val profile = app.profileEngine.findById(cfg.activeProfileId)
                if (profile != null) {
                    val (applied, _) = app.profileEngine.applyProfile(profile)
                    notifyBoot(context, "Obsidian Profile Applied", "${profile.nameEn} ($applied knobs applied).", false)
                }

                // Clear bootloop sentinel after 60s of stable operation
                delay(60_000L)
                app.preferences.setBootAttemptPending(false)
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
