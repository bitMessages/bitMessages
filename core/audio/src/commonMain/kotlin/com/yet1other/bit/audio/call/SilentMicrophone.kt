package com.yet1other.bit.audio.call

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.domain.audio.SpeechFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** The clock of a line that only listens: a frame of silence each 20 ms, late ones at once. It never completes. */
internal fun silentMicrophone(clock: MonotonicClock): Flow<ShortArray> = flow {
    val silence = ShortArray(SpeechFormat.FRAME_SAMPLES)
    var at = clock.nowMs()
    while (true) {
        emit(silence)
        at += SpeechFormat.FRAME_MS
        delay(at - clock.nowMs())
    }
}
