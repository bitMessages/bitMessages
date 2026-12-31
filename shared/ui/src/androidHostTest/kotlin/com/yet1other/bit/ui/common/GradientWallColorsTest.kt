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

    @Test
    fun pureBlackIsBlackBesideTheLines() {
        assertEquals(Color.Black, colors(AppPalette.entries.first(), dark = true, pureBlack = true).cover)
    }
}
