package com.abdoelbanaa.obsidianstudio.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.abdoelbanaa.obsidianstudio.ObsidianApplication
import com.abdoelbanaa.obsidianstudio.core.ai.AiWorkloadClass
import com.abdoelbanaa.obsidianstudio.core.ai.ObsidianAiRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AiNotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ObsidianApplication ?: return
        val action = intent.action ?: return

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(ObsidianAiRuntime.AI_PROMPT_NOTIF_ID)

        val classId = intent.getIntExtra(EXTRA_CLASS_ID, AiWorkloadClass.GAMING.kernelId)
        val workload = AiWorkloadClass.fromKernelId(classId)
        val pkg = intent.getStringExtra(EXTRA_PKG).orEmpty()
        val label = intent.getStringExtra(EXTRA_LABEL).orEmpty()

        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    ACTION_ACTIVATE -> app.aiRuntime.handleUserNotificationAction(
                        workload = workload,
                        packageName = pkg,
                        appLabel = label,
                        accepted = true,
                        alwaysAuto = false
                    )
                    ACTION_ALWAYS_AUTO -> app.aiRuntime.handleUserNotificationAction(
                        workload = workload,
                        packageName = pkg,
                        appLabel = label,
                        accepted = true,
                        alwaysAuto = true
                    )
                    ACTION_DISMISS -> app.aiRuntime.handleUserNotificationAction(
                        workload = workload,
                        packageName = pkg,
                        appLabel = label,
                        accepted = false,
                        alwaysAuto = false
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_ACTIVATE = "com.abdoelbanaa.obsidianstudio.ACTION_AI_ACTIVATE"
        const val ACTION_ALWAYS_AUTO = "com.abdoelbanaa.obsidianstudio.ACTION_AI_ALWAYS_AUTO"
        const val ACTION_DISMISS = "com.abdoelbanaa.obsidianstudio.ACTION_AI_DISMISS"
        const val EXTRA_CLASS_ID = "extra_class_id"
        const val EXTRA_PKG = "extra_pkg"
        const val EXTRA_LABEL = "extra_label"
    }
}
