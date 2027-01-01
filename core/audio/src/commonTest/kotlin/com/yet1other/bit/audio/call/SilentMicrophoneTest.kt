package com.yet1other.bit.audio.call

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.domain.audio.SpeechFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class SilentMicrophoneTest {

    @Test
    fun givesSilenceEachTwentyMillisecondsAndMakesUpForASlowReader() = runTest {
        val times = mutableListOf<Long>()

        val frames =
            silentMicrophone(MonotonicClock { currentTime })
                .onEach {
                    times += currentTime
                    if (times.size == 2) delay(50)
                }
                .take(6)
                .toList()

        assertEquals(listOf<Long>(0, 20, 70, 70, 80, 100), times)
        assertTrue(frames.all { it.size == SpeechFormat.FRAME_SAMPLES && it.all { sample -> sample.toInt() == 0 } })
    }
}
