package com.yet1other.bit.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.yet1other.bit.resources.AppPalette
import com.yet1other.bit.resources.appColorScheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GradientWallColorsTest {
    private fun colors(palette: AppPalette, dark: Boolean, pureBlack: Boolean = false) =
        gradientWallColors(appColorScheme(palette, dark, pureBlack), dark, pureBlack)

    @Test
    fun theLinesAreDarkerThanTheGradientInALightThemeAndBrighterThanTheCoverInADarkOne() {
        AppPalette.entries.forEach { palette ->
            val light = colors(palette, dark = false)
            assertTrue(light.points.all { it.luminance() > light.cover.luminance() }, "$palette light")
            assertEquals(false, light.throughLines)

            val dark = colors(palette, dark = true)
            assertTrue(dark.points.all { it.luminance() > dark.cover.luminance() }, "$palette dark")
            assertEquals(true, dark.throughLines)
        }
    }

    @Test
    fun theBackgroundIsLightInALightThemeAndDarkInADarkOneWithEveryPalette() {
        AppPalette.entries.forEach { palette ->
            assertTrue(colors(palette, dark = false).points.all { it.luminance() > 0.25f }, "$palette light")
            assertTrue(colors(palette, dark = true).cover.luminance() < 0.05f, "$palette dark")
        }
    }

    /** The bubbles have no border. With [MIN_CONTRAST] their edges show wherever the gradient's colours are. */
    @Test
    fun bothBubblesStandOutFromTheWholeGradientInALightThemeWithEveryPalette() {
        AppPalette.entries.forEach { palette ->
            val scheme = appColorScheme(palette, dark = false, pureBlack = false)
            val gradient = FreeformGradient(colors(palette, dark = false).points)
            val shades =
                (0 until FreeformGradient.STOPS)
                    .flatMap { gradient.pixelsAt(it.toFloat()).argb.asIterable() }
                    .distinct()
                    .map { Color(it) }
            for (bubble in listOf(scheme.primaryContainer, scheme.surfaceContainerHigh)) {
                val lowest = shades.minOf { contrast(it, bubble) }
                assertTrue(lowest >= MIN_CONTRAST, "$palette: $lowest")
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test
    fun pureBlackIsBlackBesideTheLines() {
        assertEquals(Color.Black, colors(AppPalette.entries.first(), dark = true, pureBlack = true).cover)
    }

    private companion object {
        const val MIN_CONTRAST = 1.25f
    }
}
