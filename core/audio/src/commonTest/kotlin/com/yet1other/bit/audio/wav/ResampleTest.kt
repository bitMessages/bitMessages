package com.yet1other.bit.audio.wav

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame

class ResampleTest {
    @Test
    fun fortyEightToSixteenAveragesEachThree() {
        assertContentEquals(shortArrayOf(2, 30), Resample.of(shortArrayOf(1, 2, 3, 30, 30, 30), 48_000, 16_000))
    }

    @Test
    fun aRestShorterThanAStepIsDropped() {
        assertEquals(1, Resample.of(ShortArray(5), 48_000, 16_000).size)
    }

    @Test
    fun anotherRatioInterpolates() {
        val out = Resample.of(shortArrayOf(0, 100, 200, 300), 24_000, 16_000)

        assertContentEquals(shortArrayOf(0, 150), out)
    }

    @Test
    fun theSameRateIsUntouched() {
        val samples = shortArrayOf(1, 2)
        assertSame(samples, Resample.of(samples, 16_000, 16_000))
    }

    @Test
    fun theFullRangeDoesNotOverflow() {
        val out = Resample.of(ShortArray(3) { Short.MAX_VALUE }, 48_000, 16_000)
        assertContentEquals(shortArrayOf(Short.MAX_VALUE), out)
    }
}
