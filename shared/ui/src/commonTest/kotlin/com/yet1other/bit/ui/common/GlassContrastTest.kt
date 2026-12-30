package com.yet1other.bit.ui.common

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.yet1other.bit.resources.AppPalette
import com.yet1other.bit.resources.appColorScheme
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The search field's hint and icon, and the icon of the Close circle beside it, on their glass with a list of any
 * colours under it.
 */
class GlassContrastTest {

    private val behind =
        mapOf(
            "white" to Color.White,
            "black" to Color.Black,
            // Avatars, which stay a patch of their colour under the blur.
            "red" to Color.Red,
            "green" to Color.Green,
            "blue" to Color.Blue,
            "yellow" to Color.Yellow,
            "cyan" to Color.Cyan,
            "magenta" to Color.Magenta,
        )

    @Test fun theHintIsReadableOverAnyListInEveryPalette() = assertReadable { it.onSurfaceVariant }

    /** The folded tab keeps its icon's colour: this one on Android, onSurface on iOS. */
    @Test
    fun theIconOfTheCloseCircleIsReadableToo() {
        assertReadable { it.onSecondaryContainer }
        assertReadable { it.onSurface }
    }

    private fun assertReadable(content: (ColorScheme) -> Color) {
        val low =
            AppPalette.entries.flatMap { palette ->
                listOf(
                        "light" to appColorScheme(palette, dark = false),
                        "dark" to appColorScheme(palette, dark = true),
                        "pure black" to appColorScheme(palette, dark = true, pureBlack = true),
                    )
                    .flatMap { (theme, colors) ->
                        val glass =
                            behind.mapValues { (_, colour) -> ownGlassTint(colors).compositeOver(colour) } +
                                ("solid" to colors.surfaceContainerHigh)
                        glass
                            .mapValues { (_, field) -> contrast(content(colors), field) }
                            .filterValues { it < 4.5f }
                            .map { (name, ratio) -> "$palette $theme over $name: $ratio" }
                    }
            }
        assertEquals(emptyList(), low)
    }

    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
