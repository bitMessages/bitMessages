package com.yet1other.bit.audio.call

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Where a call is heard: headphones when there are some, otherwise the loudspeaker or the earpiece. Headphones that
 * come or go in the middle of a call are followed. Before Android 12 Bluetooth headphones are not used: they would need
 * a second way of connecting, for phones that grow fewer.
 */
internal class CallRoute(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    @Volatile private var speaker = false

    private val devices =
        object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = choose()

            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = choose()
        }

    fun take(speaker: Boolean) {
        this.speaker = speaker
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        audio.registerAudioDeviceCallback(devices, Handler(Looper.getMainLooper()))
        choose()
    }

    fun setSpeaker(on: Boolean) {
        speaker = on
        choose()
    }

    fun giveBack() {
        audio.unregisterAudioDeviceCallback(devices)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) audio.clearCommunicationDevice() else loudspeaker(false)
        audio.mode = AudioManager.MODE_NORMAL
    }

    private fun choose() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val all = audio.availableCommunicationDevices
            val builtIn = if (speaker) AudioDeviceInfo.TYPE_BUILTIN_SPEAKER else AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
            val device = all.firstOrNull { it.type in HEADPHONES } ?: all.firstOrNull { it.type == builtIn }
            device?.let(audio::setCommunicationDevice)
        } else {
            val wired = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in WIRED }
            loudspeaker(speaker && !wired)
        }
    }

    /** The only way before Android 12. */
    @Suppress("DEPRECATION")
    private fun loudspeaker(on: Boolean) {
        audio.isSpeakerphoneOn = on
    }

    private companion object {
        val WIRED =
            setOf(
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
            )
        val HEADPHONES =
            WIRED +
                setOf(
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_BLE_HEADSET,
                    AudioDeviceInfo.TYPE_HEARING_AID,
                )
    }
}
