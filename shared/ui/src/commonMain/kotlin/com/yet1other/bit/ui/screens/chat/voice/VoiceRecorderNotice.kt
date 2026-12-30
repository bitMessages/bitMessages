package com.yet1other.bit.ui.screens.chat.voice

import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent.Reason
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.voice_microphone_denied
import com.yet1other.bit.resources.voice_recording_failed
import org.jetbrains.compose.resources.StringResource

/** The snackbar after a hold that recorded nothing (Output.Unavailable, the chat's Notice.VoiceUnavailable). */
internal val Reason.message: StringResource
    get() =
        when (this) {
            Reason.MicrophoneDenied -> Res.string.voice_microphone_denied
            Reason.RecordingFailed -> Res.string.voice_recording_failed
        }
