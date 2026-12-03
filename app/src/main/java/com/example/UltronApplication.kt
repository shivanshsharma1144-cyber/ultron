package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.di.UltronContainer
import com.example.service.ScreenCaptureService
import com.example.service.UltronForegroundService

class UltronApplication : Application() {

    lateinit var container: UltronContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = UltronContainer(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return

            val wakeChannel = NotificationChannel(
                UltronForegroundService.CHANNEL_ID,
                getString(R.string.notif_channel_wake_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_wake_desc)
                setShowBadge(false)
            }

            val captureChannel = NotificationChannel(
                ScreenCaptureService.CHANNEL_ID,
                getString(R.string.notif_channel_capture_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_capture_desc)
                setShowBadge(false)
            }

            nm.createNotificationChannel(wakeChannel)
            nm.createNotificationChannel(captureChannel)
        }
    }
}
