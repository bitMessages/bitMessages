package com.yet1other.bit.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur

/** Which screen edge a [HazeBand] sits on; the blur and the wash are strongest at that edge. */
internal enum class HazeBandEdge { Top, Bottom }

/**
 * The soft band behind the floating tab bar and the tab's top row (design N6, "Haze band"): content under it
 * blurs progressively (14 dp at the edge, none at the inner end) under a surface wash that fades from 78 %
 * at the edge to 0. Where there is no blur (Android 11 and lower, iOS Reduce Transparency) the wash alone
 * carries it, from 94 %. Haze blurs on iOS by default, so Reduce Transparency is read here and turns the blur off.
 * It never takes touches; the controls float above it.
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
    val solid = rememberReduceTransparency()
    val style = remember(edge, color, solid) { hazeBandStyle(edge, color, blur = !solid) }
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .hazeBlur(HazeInput.Sources(state), style = style),
    )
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

/** [blur] false (Reduce Transparency) leaves only the fallback wash; true keeps Haze's own platform default. */
internal fun hazeBandStyle(edge: HazeBandEdge, color: Color, blur: Boolean = true): HazeBlurStyle = HazeBlurStyle {
    if (!blur) blurEnabled(false)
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
    fallbackColorEffect(HazeColorEffect.tint(washBrush(edge, color, FallbackWashAlpha)))
}

private val HazeBandBlur = 14.dp
private const val WashAlpha = 0.78f
private const val FallbackWashAlpha = 0.94f
