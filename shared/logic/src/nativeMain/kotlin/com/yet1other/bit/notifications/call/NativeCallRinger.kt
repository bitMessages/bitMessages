package com.yet1other.bit.notifications.call

import kotlin.time.Duration.Companion.seconds
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import platform.AudioToolbox.AudioServicesPlaySystemSound
import platform.AudioToolbox.kSystemSoundID_Vibrate

/** The iPhone vibrates: the ringtone of the user is not open to apps. */
class NativeCallRinger : CallRinger {
    private val scope: CoroutineScope = MainScope()
    private var ringing: Job? = null

    override fun start() {
        ringing?.cancel()
        ringing = scope.launch {
            while (isActive) {
                @OptIn(ExperimentalForeignApi::class) AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
                delay(PAUSE)
            }
        }
    }

    override fun stop() {
        ringing?.cancel()
        ringing = null
    }

    private companion object {
        val PAUSE = 2.seconds
    }
}
