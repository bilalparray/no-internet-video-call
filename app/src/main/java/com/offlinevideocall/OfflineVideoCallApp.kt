package com.offlinevideocall

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.offlinevideocall.util.Constants
import dagger.hilt.android.HiltAndroidApp

/**
 * Application entry point. Annotated with [HiltAndroidApp] to trigger Hilt's code generation
 * and create the application-level dependency container.
 */
@HiltAndroidApp
class OfflineVideoCallApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createCallNotificationChannel()
    }

    private fun createCallNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            Constants.CALL_NOTIFICATION_CHANNEL_ID,
            getString(R.string.call_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.call_notification_channel_desc)
            setShowBadge(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }
}
