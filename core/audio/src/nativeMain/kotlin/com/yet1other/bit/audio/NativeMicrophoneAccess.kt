package com.yet1other.bit.audio

import com.yet1other.bit.domain.audio.MicrophoneAccess
import com.yet1other.bit.domain.audio.MicrophonePermission
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.AVFAudio.*
import platform.Foundation.NSBundle
import kotlin.coroutines.resume

/**
 * The record permission of the audio session. Asking without NSMicrophoneUsageDescription in Info.plist ends the
 * app, and the app has none while the mic is disabled (ADR-017): then the answer is [MicrophonePermission.Denied]
 * and nothing is asked. The PR of package C has the Info.plist text for M7.
 */
internal class NativeMicrophoneAccess : MicrophoneAccess {

    override suspend fun current(): MicrophonePermission {
        if (!declared()) return MicrophonePermission.Denied
        return when (AVAudioSession.sharedInstance().recordPermission) {
            AVAudioSessionRecordPermissionGranted -> MicrophonePermission.Granted
            AVAudioSessionRecordPermissionDenied -> MicrophonePermission.Denied
            else -> MicrophonePermission.NotAsked
        }
    }

    override suspend fun request(): MicrophonePermission {
        if (current() != MicrophonePermission.NotAsked) return current()
        return suspendCancellableCoroutine { continuation ->
            AVAudioSession.sharedInstance().requestRecordPermission { granted ->
                continuation.resume(if (granted) MicrophonePermission.Granted else MicrophonePermission.Denied)
            }
        }
    }

    private fun declared(): Boolean = NSBundle.mainBundle.objectForInfoDictionaryKey(USAGE_KEY) != null

    private companion object {
        const val USAGE_KEY = "NSMicrophoneUsageDescription"
    }
}
