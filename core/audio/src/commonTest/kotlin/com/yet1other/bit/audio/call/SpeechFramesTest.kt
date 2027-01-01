package com.yet1other.bit.audio.call

import com.yet1other.bit.domain.audio.SpeechFormat
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SpeechFramesTest {

    @Test
    fun theSameRateIsOnlyCut() {
        val frames = SpeechFrames(16_000)
        val samples = ShortArray(700) { it.toShort() }

        samples.forEach(frames::add)

        assertContentEquals(samples.copyOfRange(0, 320), frames.next())
        assertContentEquals(samples.copyOfRange(320, 640), frames.next())
        assertNull(frames.next(), "the rest waits for more")
    }

    @Test
    fun fortyEightToSixteenAveragesEachThreeAlsoOverTheEdgeOfABlock() {
        val frames = SpeechFrames(48_000)
        repeat(320) { listOf<Short>(1, 2, 3).forEach(frames::add) }

        assertContentEquals(ShortArray(320) { 2 }, frames.next())
    }

    @Test
    fun aRateThatIsNoWholeStepKeepsItsLengthAndItsLevel() {
        for (rate in listOf(8_000, 24_000, 44_100)) {
            val frames = SpeechFrames(rate)
            var count = 0
            // One second, taken as it comes.
            repeat(rate) {
                frames.add(1_000)
                frames.next()?.let { frame ->
                    count++
                    assertTrue(frame.all { it.toInt() == 1_000 }, "$rate Hz")
                }
            }
            assertEquals(1_000 / SpeechFormat.FRAME_MS, count, "$rate Hz")
        }
    }

    @Test
    fun soundThatNobodyTakesDropsTheOldest() {
        val frames = SpeechFrames(16_000)
        repeat(12) { frame -> repeat(320) { frames.add(frame.toShort()) } }

        assertEquals(2, assertNotNull(frames.next())[0])
        repeat(9) { assertNotNull(frames.next()) }
        assertNull(frames.next())
    }
}
