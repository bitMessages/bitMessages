package com.yet1other.bit.ui.common

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

class FreeformGradientTest {
    private val colors = listOf(Color.Red, Color.Green, Color.Blue, Color.Yellow)
    private val gradient = FreeformGradient(colors)

    private fun channels(argb: Int) = listOf(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF)

    private fun farthest(a: IntArray, b: IntArray): Int =
        a.indices.maxOf { i -> channels(a[i]).zip(channels(b[i])).maxOf { (x, y) -> abs(x - y) } }

    @Test
    fun everyPixelIsOpaqueAndNextToItsNeighboursInColour() {
        val pixels = gradient.pixelsAt(0f)

        assertTrue(pixels.argb.all { it ushr 24 == 0xFF })
        val jump =
            pixels.argb.indices
                .filter { it % pixels.width != 0 }
                .maxOf { i ->
                    channels(pixels.argb[i]).zip(channels(pixels.argb[i - 1])).maxOf { (a, b) -> abs(a - b) }
                }
        assertTrue(jump <= 24, "a jump of $jump would show as an edge")
    }

    @Test
    fun oneColourInAllPointsIsThatColourEverywhere() {
        val pixels = FreeformGradient(List(4) { Color(0xFF336699) }).pixelsAt(3f)

        assertTrue(pixels.argb.all { it == 0xFF336699.toInt() })
    }

    @Test
    fun aStepMovesTheColoursAndAWholeRoundBringsThemBack() {
        val start = gradient.pixelsAt(0f).argb

        assertTrue(farthest(start, gradient.pixelsAt(1f).argb) > 60)
        assertContentEquals(start, gradient.pixelsAt(FreeformGradient.STOPS.toFloat()).argb)
    }

    @Test
    fun aSmallPartOfAStepIsASmallChange() {
        assertTrue(farthest(gradient.pixelsAt(7.98f).argb, gradient.pixelsAt(8f).argb) < 12)
    }
}
