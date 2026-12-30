package com.yet1other.bit.resources

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame

class AppPaletteTest {
    @Test
    fun bitMessagesComesFirstAndPurpleKeepsItsColours() {
        assertEquals(AppPalette.BitMessages, AppPalette.entries.first())
        assertSame(BitMessagesLightColorScheme, appColorScheme(AppPalette.BitMessages, dark = false))
        assertSame(BitMessagesDarkColorScheme, appColorScheme(AppPalette.BitMessages, dark = true))
        assertSame(AppLightColorScheme, appColorScheme(AppPalette.Purple, dark = false))
        assertSame(AppDarkColorScheme, appColorScheme(AppPalette.Purple, dark = true))
    }

    @Test
    fun everyPaletteHasItsOwnPrimaryInBothThemes() {
        val light = AppPalette.entries.map { appColorScheme(it, dark = false).primary }
        val dark = AppPalette.entries.map { appColorScheme(it, dark = true).primary }
        assertEquals(AppPalette.entries.size, light.toSet().size)
        assertEquals(AppPalette.entries.size, dark.toSet().size)
    }

    @Test
    fun pureBlackOnlyChangesTheDarkTheme() {
        AppPalette.entries.forEach { palette ->
            assertEquals(appColorScheme(palette, dark = false), appColorScheme(palette, dark = false, pureBlack = true))

            val black = appColorScheme(palette, dark = true, pureBlack = true)
            assertEquals(Color.Black, black.surface)
            assertEquals(Color.Black, black.background)
            assertEquals(Color.Black, black.surfaceContainerLowest)
            assertNotEquals(Color.Black, black.surfaceContainerHigh, "raised surfaces stay a touch lighter")
            assertEquals(appColorScheme(palette, dark = true).primary, black.primary, "accents keep their colour")
        }
    }

    /** Text at 4.5:1 on everything it is put on, outlines and icons at 3:1, in both themes and with pure black. */
    @Test
    fun everyPaletteKeepsItsContrast() {
        val low =
            AppPalette.entries.flatMap { palette ->
                listOf(
                        "light" to appColorScheme(palette, dark = false),
                        "dark" to appColorScheme(palette, dark = true),
                        "pure black" to appColorScheme(palette, dark = true, pureBlack = true),
                    )
                    .flatMap { (theme, scheme) ->
                        // Grey's container is a mid grey: icons on it that are not onPrimaryContainer are too faint (as
                        // designed, pass 11).
                        val icons =
                            if (palette == AppPalette.Grey) scheme.iconPairs() - GREY_LOW else scheme.iconPairs()
                        (scheme.textPairs().tooLow(4.5f) + icons.tooLow(3f)).map { "$palette $theme: $it" }
                    }
            }
        assertEquals(emptyList(), low)
    }

    private fun Map<String, Pair<Color, Color>>.tooLow(limit: Float) = mapValues { (_, pair) ->
        contrast(pair.first, pair.second)
    }
        .filterValues { it < limit }
        .map { "${it.key} ${it.value}" }

    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    private fun ColorScheme.surfaces() =
        mapOf(
            "surface" to surface,
            "surfaceDim" to surfaceDim,
            "surfaceBright" to surfaceBright,
            "containerLowest" to surfaceContainerLowest,
            "containerLow" to surfaceContainerLow,
            "container" to surfaceContainer,
            "containerHigh" to surfaceContainerHigh,
            "containerHighest" to surfaceContainerHighest,
        )

    private fun ColorScheme.textPairs() =
        mapOf(
            "primary" to (onPrimary to primary),
            "primaryContainer" to (onPrimaryContainer to primaryContainer),
            "secondary" to (onSecondary to secondary),
            "secondaryContainer" to (onSecondaryContainer to secondaryContainer),
            "tertiary" to (onTertiary to tertiary),
            "tertiaryContainer" to (onTertiaryContainer to tertiaryContainer),
            "error" to (onError to error),
            "errorContainer" to (onErrorContainer to errorContainer),
            "inverse" to (inverseOnSurface to inverseSurface),
            "inversePrimary" to (inversePrimary to inverseSurface),
            "primaryFixed" to (onPrimaryFixed to primaryFixed),
            "primaryFixedDim" to (onPrimaryFixed to primaryFixedDim),
            "primaryFixedVariant" to (onPrimaryFixedVariant to primaryFixed),
            "secondaryFixed" to (onSecondaryFixed to secondaryFixed),
            "secondaryFixedDim" to (onSecondaryFixed to secondaryFixedDim),
            "secondaryFixedVariant" to (onSecondaryFixedVariant to secondaryFixed),
            "tertiaryFixed" to (onTertiaryFixed to tertiaryFixed),
            "tertiaryFixedDim" to (onTertiaryFixed to tertiaryFixedDim),
            "tertiaryFixedVariant" to (onTertiaryFixedVariant to tertiaryFixed),
            "primary on surface" to (primary to surface),
            "error on surface" to (error to surface),
        ) +
            surfaces().flatMap { (name, surface) ->
                listOf(
                    "onSurface on $name" to (onSurface to surface),
                    "onSurfaceVariant on $name" to (onSurfaceVariant to surface),
                )
            }

    private fun ColorScheme.iconPairs() =
        mapOf(
            "outline" to (outline to surface),
            "primary on its container" to (primary to primaryContainer),
            "primary on containerHighest" to (primary to surfaceContainerHighest),
            "tertiary on surface" to (tertiary to surface),
            "error on its container" to (error to errorContainer),
            "error on primaryContainer" to (error to primaryContainer),
        )

    @Test
    fun wallpaperColoursWinOverThePalette() {
        val wallpaper = GreenLightColorScheme
        assertSame(wallpaper, appColorScheme(AppPalette.Red, dark = false, wallpaper = wallpaper))
    }

    private companion object {
        val GREY_LOW = setOf("primary on its container", "error on primaryContainer")
    }
}
