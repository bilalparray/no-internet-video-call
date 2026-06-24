package com.offlinevideocall.data.webrtc

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages in-call audio: requests audio focus, switches between earpiece/speaker, and routes
 * to a connected Bluetooth headset (SCO) when present.
 */
@Singleton
class AudioRouteManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var savedMode = AudioManager.MODE_NORMAL

    fun startCallAudio() {
        savedMode = audioManager.mode
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        requestFocus()
        // Prefer Bluetooth if available, otherwise default to speaker for video calls.
        if (hasBluetoothHeadset()) {
            enableBluetooth(true)
        } else {
            setSpeaker(true)
        }
    }

    fun stopCallAudio() {
        enableBluetooth(false)
        setSpeaker(false)
        abandonFocus()
        audioManager.mode = savedMode
    }

    /** Toggles the loudspeaker. Returns the resulting speaker-on state. */
    fun setSpeaker(on: Boolean): Boolean {
        @Suppress("DEPRECATION")
        audioManager.isSpeakerphoneOn = on
        return on
    }

    fun isSpeakerOn(): Boolean = audioManager.isSpeakerphoneOn

    fun hasBluetoothHeadset(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            return devices.any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
            }
        }
        @Suppress("DEPRECATION")
        return audioManager.isBluetoothScoAvailableOffCall
    }

    @Suppress("DEPRECATION")
    fun enableBluetooth(enable: Boolean): Boolean {
        return try {
            if (enable) {
                audioManager.startBluetoothSco()
                audioManager.isBluetoothScoOn = true
                setSpeaker(false)
                true
            } else {
                audioManager.isBluetoothScoOn = false
                audioManager.stopBluetoothSco()
                false
            }
        } catch (e: SecurityException) {
            false
        }
    }

    private fun requestFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .build()
            focusRequest?.let { audioManager.requestAudioFocus(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                null,
                AudioManager.STREAM_VOICE_CALL,
                AudioManager.AUDIOFOCUS_GAIN,
            )
        }
    }

    private fun abandonFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(null)
        }
    }
}
