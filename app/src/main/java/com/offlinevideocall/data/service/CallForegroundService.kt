package com.offlinevideocall.data.service

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.offlinevideocall.R
import com.offlinevideocall.presentation.MainActivity
import com.offlinevideocall.util.Constants
import dagger.hilt.android.AndroidEntryPoint

/**
 * Foreground service that keeps the process alive (and the WebRTC peer connection running)
 * while the app is backgrounded or in Picture-in-Picture. It does not own the media; it simply
 * guarantees the OS will not kill the call.
 */
@AndroidEntryPoint
class CallForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundWithType()
        return START_STICKY
    }

    private fun startForegroundWithType() {
        val notification = buildNotification()
        try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                    // On Android 14+ the FGS type must match the runtime permissions actually
                    // granted, otherwise the system throws SecurityException. Build the mask from
                    // whatever the user granted so we never request a type we can't back.
                    startForeground(Constants.CALL_NOTIFICATION_ID, notification, resolveServiceType())
                }

                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                    startForeground(
                        Constants.CALL_NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
                    )
                }

                else -> startForeground(Constants.CALL_NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            // Never let a foreground-service failure crash the call. The call itself keeps running
            // in-process; we just lose the background guarantee.
            Log.e(TAG, "startForeground failed; continuing without FGS", t)
            stopSelf()
        }
    }

    /** Builds the FGS type mask, including camera/microphone only when their runtime perms exist. */
    private fun resolveServiceType(): Int {
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        if (isGranted(Manifest.permission.CAMERA)) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        }
        if (isGranted(Manifest.permission.RECORD_AUDIO)) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        return type
    }

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun buildNotification(): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, Constants.CALL_NOTIFICATION_CHANNEL_ID)
            .setContentTitle(getString(R.string.ongoing_call))
            .setContentText(getString(R.string.tap_to_return))
            .setSmallIcon(R.drawable.ic_call)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(contentIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    companion object {
        private const val TAG = "CallFgService"

        fun start(context: Context) {
            val intent = Intent(context, CallForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CallForegroundService::class.java))
        }
    }
}
