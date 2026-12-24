package com.yet1other.bit.domain.audio

/**
 * A recorded note as it is sent ([VoiceCodec.OpusFrames], draft ADR-040 amendment 1): [content] is its frames, each
 * `length(1) ‖ frame`; [durationMs] its length; [waveform] its bars, 0..255 each.
 */
class EncodedVoice(val content: ByteArray, val durationMs: Long, val waveform: List<Int>)
