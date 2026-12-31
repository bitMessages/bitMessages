package com.yet1other.bit.messaging.model

/**
 * A recorded voice note: [frames] are Opus frames of 20 ms (ADR-047 settings), each `len(1) ‖ frame`; [waveform] is
 * 1..64 bars of 0..255 for the bubble.
 */
class VoiceNote(val frames: ByteArray, val durationMs: Long, val waveform: List<Int>)
