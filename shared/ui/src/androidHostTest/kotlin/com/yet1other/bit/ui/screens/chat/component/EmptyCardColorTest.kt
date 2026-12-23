package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.yet1other.bit.resources.AppPalette
import com.yet1other.bit.resources.appColorScheme
import kotlin.test.Test
import kotlin.test.assertTrue

/** WCAG AA for the text of an empty chat's card. No background is darker than black or lighter than white. */
class EmptyCardColorTest {

    @Test
    fun theTextIsReadableOverAnyBackground() {
        for (palette in AppPalette.entries) for (dark in listOf(false, true)) for (pureBlack in listOf(false, dark)) {
            val scheme = appColorScheme(palette, dark = dark, pureBlack = pureBlack)
            for (background in listOf(Color.Black, Color.White)) {
                val card = emptyCardColor(scheme, solid = false).compositeOver(background)
                for (text in listOf(scheme.onSurface, scheme.onSurfaceVariant)) {
                    val contrast = contrast(card, text)
                    assertTrue(contrast >= 4.5f, "$palette dark=$dark black=$pureBlack over $background: $contrast")
                }
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
        return (high + 0.05f) / (low + 0.05f)
    }
}
