package com.abdoelbanaa.obsidianstudio

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.abdoelbanaa.obsidianstudio.core.data.AppPreferences
import com.abdoelbanaa.obsidianstudio.core.data.ObsidianDatabase
import com.abdoelbanaa.obsidianstudio.core.kernel.KernelRepository
import com.abdoelbanaa.obsidianstudio.core.profiles.ProfileEngine
import com.abdoelbanaa.obsidianstudio.core.reports.ReportGenerator
import com.abdoelbanaa.obsidianstudio.core.root.RootShell

class ObsidianApplication : Application() {

    lateinit var database: ObsidianDatabase
        private set
    lateinit var preferences: AppPreferences
        private set
    lateinit var kernelRepository: KernelRepository
        private set
    lateinit var profileEngine: ProfileEngine
        private set
    lateinit var reportGenerator: ReportGenerator
        private set

    override fun onCreate() {
        super.onCreate()
        RootShell.configure()
        database = ObsidianDatabase(this)
        preferences = AppPreferences(this)
        kernelRepository = KernelRepository()
        profileEngine = ProfileEngine(database, preferences, kernelRepository)
        reportGenerator = ReportGenerator(this, database)
        createNotificationChannels()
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
    }

    companion object {
        const val CHANNEL_MONITOR = "obsidian_monitor"
        const val CHANNEL_BOOT = "obsidian_boot"
    }
}
