package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTheme
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurDefaults
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur

/** Which screen edge a [HazeBand] sits on; the blur and the wash are strongest at that edge. */
internal enum class HazeBandEdge {
    Top,
    Bottom,
}

/**
 * The soft band behind the floating tab bar and the tab's top row (design N6, "Haze band"): content under it blurs
 * progressively (14 dp at the edge, none at the inner end) under a surface wash that fades from 78 % at the edge to 0.
 * Where there is no blur (Android 11 and lower, iOS Reduce Transparency) Haze is not used: [fallbackBrush] fades in
 * over [FallbackFade] at the inner end and is nearly the surface from there to the edge, so nothing stays sharp between
 * the controls. It never takes touches; the controls float above it.
 *
 * The content behind must carry `hazeSource(state)`. [height] includes the system bar inset at the edge.
 */
@Composable
internal fun HazeBand(
    state: HazeState,
    edge: HazeBandEdge,
    height: Dp,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
) {
    // Not Haze's own fallback: it multiplies the wash by the progressive ramp of the blur.
    val solid = rememberReduceTransparency() || !HazeBlurDefaults.isBlurEnabledByDefault()
    val effect =
        if (solid) {
            Modifier.background(fallbackBrush(edge, color, fallbackFade(height)))
        } else {
            val style = remember(edge, color) { hazeBandStyle(edge, color) }
            Modifier.hazeBlur(HazeInput.Sources(state), style = style)
        }
    Box(modifier.fillMaxWidth().height(height).then(effect))
}

/** The part of a band of [height] that the fallback fades over: [FallbackFade], and half of a low band at most. */
private fun fallbackFade(height: Dp): Float = if (height > FallbackFade * 2) FallbackFade / height else 0.5f

/** Clear at the inner end, [FallbackAlpha] after [fade] (a part of the band) and from there to the screen edge. */
private fun fallbackBrush(edge: HazeBandEdge, color: Color, fade: Float): Brush {
    val clear = color.copy(alpha = 0f)
    val half = color.copy(alpha = FallbackAlpha * 0.6f)
    val full = color.copy(alpha = FallbackAlpha)
    return when (edge) {
        HazeBandEdge.Top -> Brush.verticalGradient(0f to full, 1f - fade to full, 1f - fade / 2 to half, 1f to clear)
        HazeBandEdge.Bottom -> Brush.verticalGradient(0f to clear, fade / 2 to half, fade to full, 1f to full)
    }
}

/** A wash brush from [edgeAlpha] at the band's edge to clear at its inner end. */
private fun washBrush(edge: HazeBandEdge, color: Color, edgeAlpha: Float): Brush {
    val strong = color.copy(alpha = edgeAlpha)
    val clear = color.copy(alpha = 0f)
    return when (edge) {
        HazeBandEdge.Top -> Brush.verticalGradient(listOf(strong, clear))
        HazeBandEdge.Bottom -> Brush.verticalGradient(listOf(clear, strong))
    }
}

internal fun hazeBandStyle(edge: HazeBandEdge, color: Color): HazeBlurStyle = HazeBlurStyle {
    blurRadius(HazeBandBlur)
    noiseFactor(0f)
    backgroundColor(color)
    // verticalGradient runs top to bottom: intensity 1 at the band's screen edge, 0 at its inner end.
    progressive(
        when (edge) {
            HazeBandEdge.Top -> HazeProgressive.verticalGradient(startIntensity = 1f, endIntensity = 0f)
            HazeBandEdge.Bottom -> HazeProgressive.verticalGradient(startIntensity = 0f, endIntensity = 1f)
        },
    )
    colorEffects(listOf(HazeColorEffect.tint(washBrush(edge, color, WashAlpha))))
}

/** The fallback over stripes of text colour, at the height of the bar with its search field. */
@Preview
@Composable
private fun HazeBandFallbackPreview() {
    AppTheme(darkTheme = false) {
        val colors = MaterialTheme.colorScheme
        Box(Modifier.fillMaxWidth().background(colors.surface)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(8) { Box(Modifier.fillMaxWidth().height(12.dp).background(colors.onSurface)) }
            }
            Box(
                Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(168.dp)
                    .background(fallbackBrush(HazeBandEdge.Bottom, colors.surface, fallbackFade(168.dp))),
            )
        }
    }
}

private val HazeBandBlur = 14.dp
private const val WashAlpha = 0.78f
private const val FallbackAlpha = 0.97f
private val FallbackFade = 40.dp
