package com.offlinevideocall.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Computes which runtime permissions are required for the current API level and
 * checks whether they are granted. Centralising this avoids API-level branching
 * being duplicated across fragments.
 */
object PermissionManager {

    /** Permissions required for the app to function, adjusted for the running API level. */
    fun requiredPermissions(): Array<String> {
        val permissions = mutableListOf(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_WIFI_STATE,
            Manifest.permission.CHANGE_WIFI_STATE,
            Manifest.permission.ACCESS_NETWORK_STATE,
        )

        // Wi-Fi Direct discovery requires location on API < 33.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            permissions += Manifest.permission.ACCESS_FINE_LOCATION
        } else {
            // Android 13+ uses the dedicated nearby-devices permission.
            permissions += Manifest.permission.NEARBY_WIFI_DEVICES
        }

        // Bluetooth headset routing.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions += Manifest.permission.BLUETOOTH_CONNECT
        }

        // Notifications for the ongoing-call foreground service.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions += Manifest.permission.POST_NOTIFICATIONS
        }

        return permissions.toTypedArray()
    }

    fun hasPermission(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasAllRequiredPermissions(context: Context): Boolean =
        requiredPermissions().all { hasPermission(context, it) }

    fun missingPermissions(context: Context): List<String> =
        requiredPermissions().filterNot { hasPermission(context, it) }
}
