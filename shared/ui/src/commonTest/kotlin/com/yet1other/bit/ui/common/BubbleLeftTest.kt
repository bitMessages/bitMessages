package com.yet1other.bit.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

/** A window 320 px wide with an 8 px margin; the bar starts at 16. */
class BubbleLeftTest {

    private fun left(center: Float, width: Int) =
        bubbleLeft(center = center, width = width, origin = 16f, windowWidth = 320, margin = 8f)

    @Test
    fun theBubbleIsOverTheMiddleOfTheLens() = assertEquals(74f, left(center = 114f, width = 80))

    @Test
    fun overTheFirstTabItStopsAtTheLeftMargin() = assertEquals(8f - 16f, left(center = 36f, width = 140))

    @Test
    fun overTheLastTabItStopsAtTheRightMargin() = assertEquals(320f - 8f - 140f - 16f, left(center = 252f, width = 140))

    @Test
    fun aBubbleWiderThanTheWindowStartsAtTheLeftMargin() = assertEquals(8f - 16f, left(center = 100f, width = 400))
}
