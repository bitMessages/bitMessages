package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.chat.ChatRepository
import kotlin.time.Duration

/**
 * A voice note in a message (draft ADR-040 amendment 1). [waveform]: its bars, 0..255 each. [partsHere] of [parts] are
 * on this phone; the run from part 0 can be played before the rest arrives ([ChatRepository.voiceContent]).
 */
data class MessageVoice(
    val duration: Duration,
    val waveform: List<Int>,
    val state: VoiceState,
    val partsHere: Int,
    val parts: Int,
)
