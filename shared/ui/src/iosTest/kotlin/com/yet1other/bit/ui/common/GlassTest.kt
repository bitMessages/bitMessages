package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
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
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/** The shadow of the glass falls around it. Inside there is the tint over the background alone. */
@OptIn(ExperimentalTestApi::class)
class GlassTest {

    @Test
    fun theShadowDoesNotShowThroughTheGlass() = listOf(false, true).forEach { dark ->
        runComposeUiTest {
            var surface = Color.Unspecified
            var tint = Color.Unspecified
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    AppTheme(darkTheme = dark) {
                        surface = MaterialTheme.colorScheme.surface
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)
                        Box(Modifier.requiredSize(140.dp, 88.dp).background(surface).testTag("back").padding(20.dp)) {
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

    private fun Color.isNear(other: Color) =
        abs(red - other.red) < 0.012f && abs(green - other.green) < 0.012f && abs(blue - other.blue) < 0.012f
}
