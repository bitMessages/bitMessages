package com.yet1other.bit.messaging.model

sealed interface SendVoiceResult {
    data class Committed(val id: MessageId) : SendVoiceResult

    data object NoSuchChat : SendVoiceResult

    data object Blocked : SendVoiceResult

    /** Not whole frames, longer than 60 s or 16 parts, or a waveform out of range. */
    data object Invalid : SendVoiceResult
}
