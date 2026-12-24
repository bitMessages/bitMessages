package com.yet1other.bit.ui.screens.chat.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TypingBubbleTest {

    @Test
    fun eachDotIsBrightestInItsOwnThirdOfTheCycle() {
        val peaks = (0 until TYPING_DOTS).map { dot -> (0..60).maxBy { step -> typingDotAlpha(step / 60f, dot) } / 60f }
        listOf(1f / 6, 3f / 6, 5f / 6).zip(peaks).forEach { (center, peak) -> assertEquals(center, peak, 1f / 60) }
        assertTrue(peaks[0] < peaks[1] && peaks[1] < peaks[2], "the dots pulse one after another: $peaks")
    }

    @Test
    fun theAlphaStaysBetweenTheRestAndFull() {
        for (dot in 0 until TYPING_DOTS) for (step in 0..100) {
            val alpha = typingDotAlpha(step / 100f, dot)
            assertTrue(alpha in 0.3f..1f, "dot $dot at $step: $alpha")
        }
        assertEquals(1f, typingDotAlpha(0.5f, 1))
        assertEquals(0.3f, typingDotAlpha(0.5f, 0), 0.0001f)
    }

    @Test
    fun theCycleJoinsWithoutAJump() {
        for (dot in 0 until TYPING_DOTS) assertEquals(typingDotAlpha(0f, dot), typingDotAlpha(1f, dot), 0.0001f)
    }
}
