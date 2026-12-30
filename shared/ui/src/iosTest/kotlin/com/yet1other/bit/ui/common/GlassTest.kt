package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTheme
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The shadow of the glass falls around it, the gloss and the rim lie under its content, and its own blur hides what is
 * behind.
 */
@OptIn(ExperimentalTestApi::class)
class GlassTest {

    @Test
    fun theShadowDoesNotShowThroughTheGlass() =
        listOf(false, true).forEach { dark ->
            runComposeUiTest {
                var surface = Color.Unspecified
                var tint = Color.Unspecified
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f)) {
                        AppTheme(darkTheme = dark) {
                            surface = MaterialTheme.colorScheme.surface
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
                            Box(
                                Modifier.requiredSize(140.dp, 88.dp).background(surface).testTag("back").padding(20.dp),
                            ) {
                                Box(Modifier.size(100.dp, 48.dp).glassSurface(CircleShape))
                            }
                        }
                    }
                }
                val pixels = onNodeWithTag("back").captureToImage().toPixelMap()
                // At the end of the control, where the gloss of its top start corner does not reach.
                val inside = pixels[20 + 82, 20 + 30]
                val expected = tint.compositeOver(surface)
                assertTrue(inside.isNear(expected), "dark $dark: $inside, not $expected")
                // Under the control: the shadow is there. On near-black it cannot be told from the background.
                if (!dark) assertTrue(pixels[70, 20 + 48 + 4].red < surface.red - 0.02f, "no shadow under the control")
            }
        }

    @Test
    fun theGlossDoesNotBleachTheContent() =
        listOf(false, true).forEach { dark ->
            runComposeUiTest {
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f)) {
                        AppTheme(darkTheme = dark) {
                            Box(
                                Modifier.requiredSize(100.dp, 48.dp)
                                    .background(MaterialTheme.colorScheme.surface)
                                    .testTag("back"),
                            ) {
                                // Where the gloss is strongest: at the top, a fifth of the way in.
                                Box(Modifier.size(100.dp, 48.dp).glassSurface(CircleShape)) {
                                    Box(Modifier.padding(start = 16.dp, top = 4.dp).size(10.dp).background(Ink))
                                }
                            }
                        }
                    }
                }
                val icon = onNodeWithTag("back").captureToImage().toPixelMap()[21, 9]
                assertTrue(icon.isNear(Ink), "dark $dark: $icon")
            }
        }

    @Test
    fun theRimIsSeenInBothThemes() =
        listOf(false, true).forEach { dark ->
            runComposeUiTest {
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f)) {
                        AppTheme(darkTheme = dark) {
                            Box(
                                Modifier.requiredSize(100.dp, 88.dp)
                                    .background(MaterialTheme.colorScheme.surface)
                                    .testTag("back")
                                    .padding(vertical = 20.dp),
                            ) {
                                Box(Modifier.size(100.dp, 48.dp).glassSurface(CircleShape, rememberHazeState()))
                            }
                        }
                    }
                }
                val pixels = onNodeWithTag("back").captureToImage().toPixelMap()
                val rim = pixels[50, 20 + 47].luminance()
                val field = pixels[50, 20 + 40].luminance()
                assertTrue(
                    if (dark) rim > field + 0.01f else rim < field - 0.1f,
                    "dark $dark: the rim $rim, the field $field",
                )
            }
        }

    @Test
    fun nothingBehindTheFieldCanBeRead() =
        listOf(false, true).forEach { dark ->
            runComposeUiTest {
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f)) {
                        AppTheme(darkTheme = dark) {
                            val haze = rememberHazeState()
                            val colors = MaterialTheme.colorScheme
                            Box(Modifier.requiredSize(200.dp, 88.dp).testTag("back")) {
                                // Strokes as wide as those of a bold name.
                                Row(Modifier.fillMaxSize().hazeSource(haze).background(colors.surface)) {
                                    repeat(50) {
                                        Box(
                                            Modifier.size(4.dp, 88.dp)
                                                .background(if (it % 2 == 0) colors.onSurface else colors.surface),
                                        )
                                    }
                                }
                                Box(Modifier.padding(20.dp).size(160.dp, 48.dp).glassSurface(CircleShape, haze))
                            }
                        }
                    }
                }
                val pixels = onNodeWithTag("back").captureToImage().toPixelMap()
                val behind = (4 until 12).map { pixels[it, 44].red }
                assertTrue(behind.max() - behind.min() > 0.5f, "the strokes are drawn")
                val inside = (70 until 130).map { pixels[it, 44].red }
                assertTrue(inside.max() - inside.min() < 0.02f, "dark $dark: ${inside.min()} to ${inside.max()}")
            }
        }

    private fun Color.isNear(other: Color) =
        abs(red - other.red) < 0.012f && abs(green - other.green) < 0.012f && abs(blue - other.blue) < 0.012f

    private companion object {
        val Ink = Color(0xFF3F4942)
    }
}
