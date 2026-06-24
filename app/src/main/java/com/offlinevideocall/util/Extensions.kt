package com.offlinevideocall.util

import android.view.View
import android.widget.Toast
import androidx.fragment.app.Fragment
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

fun View.show() {
    visibility = View.VISIBLE
}

fun View.hide() {
    visibility = View.GONE
}

fun View.invisible() {
    visibility = View.INVISIBLE
}

fun Fragment.toast(message: String) {
    Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
}

/**
 * Formats an elapsed call duration in milliseconds as mm:ss (or hh:mm:ss past one hour).
 */
fun Long.formatCallDuration(): String {
    val totalSeconds = this.milliseconds.inWholeSeconds
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

/**
 * Converts raw bytes into a colon-separated, upper-case hex fingerprint suitable for display,
 * e.g. "A1:B2:C3:...". Used for the session verification fingerprint.
 */
fun ByteArray.toFingerprint(groupSize: Int = 2): String =
    joinToString(":") { String.format("%02X", it) }
        .let { hex ->
            // Group into readable blocks of the requested size for easier visual comparison.
            hex.split(":").chunked(groupSize).joinToString("  ") { it.joinToString(":") }
        }

fun ByteArray.toHex(): String = joinToString("") { String.format("%02x", it) }
