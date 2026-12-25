package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.yet1other.bit.resources.AppPalette
import com.yet1other.bit.resources.appColorScheme
import kotlin.test.Test
import kotlin.test.assertTrue

/** The pill over a photo at its worst, a white photo: WCAG AA for the time, 3:1 for the icons. */
class OverPhotoColorsTest {

    @Test
    fun theTimeAndTheStatusAreReadableOverAWhitePhoto() {
        val pill = OverPhotoColors.container.compositeOver(Color.White)
        assertTrue(contrast(pill, OverPhotoColors.content) >= 4.5f)
        for (palette in AppPalette.entries) for (dark in listOf(false, true)) {
            val scheme = appColorScheme(palette, dark = dark, pureBlack = false)
            for (icon in listOf(OverPhotoColors.read(scheme), OverPhotoColors.failed(scheme))) {
                val contrast = contrast(pill, icon)
                assertTrue(contrast >= 3f, "$palette dark=$dark: $contrast")
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
        return (high + 0.05f) / (low + 0.05f)
    }
}
