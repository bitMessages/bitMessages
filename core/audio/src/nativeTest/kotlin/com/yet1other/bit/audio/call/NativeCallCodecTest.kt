package com.yet1other.bit.audio.call

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.domain.audio.SpeechFormat
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** The phone's own Opus as a call uses it, one frame at a time: on the simulator in CI. */
class NativeCallCodecTest {
    private val audio = NativeCallAudio(MonotonicClock { 0 }, AppDispatchers())

    @Test
    fun theCodecMakesTheFramesOfACallAndOfLive() = runTest {
        assertTrue(audio.supports(CallLimits.CALL_BIT_RATE))
        assertTrue(audio.supports(CallLimits.LIVE_BIT_RATE))
    }

    @Test
    fun aToneGoesBothWaysFrameByFrame() {
        val encoder = assertNotNull(audio.encoder(CallLimits.CALL_BIT_RATE))
        val decoder = assertNotNull(audio.decoder())
        var encoded = 0
        val heard = ArrayList<Short>()

        repeat(FRAMES) { k ->
            val frame = encoder.encode(tone(k)) ?: return@repeat
            assertEquals(30, frame.size)
            encoded++
            decoder.decode(frame)?.forEach(heard::add)
        }

        println("NativeCallCodec: $encoded of $FRAMES frames encoded, ${heard.size} samples heard")
        assertTrue(encoded >= FRAMES - LATE, "$encoded frames")
        assertTrue(heard.size >= (FRAMES - 2 * LATE) * SpeechFormat.FRAME_SAMPLES, "${heard.size} samples")
        val rms = sqrt(heard.sumOf { it.toDouble() * it } / heard.size)
        assertTrue(rms > 1_000, "still the tone, not silence: RMS $rms")
    }

    /** 440 Hz at a quarter of full scale. */
    private fun tone(frame: Int) =
        ShortArray(SpeechFormat.FRAME_SAMPLES) {
            val at = frame * SpeechFormat.FRAME_SAMPLES + it
            (8_000 * sin(2 * PI * 440 * at / SpeechFormat.SAMPLE_RATE)).toInt().toShort()
        }

    private companion object {
        const val FRAMES = 100
        const val LATE = 5
    }
}
