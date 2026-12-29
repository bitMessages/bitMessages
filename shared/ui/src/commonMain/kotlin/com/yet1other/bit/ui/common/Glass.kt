package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.LocalDarkTheme
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur

/**
 * N6 glass for small controls over a blurred band (the network chip and the search button in the tabs' top row):
 * the tint and gloss of the tab bar's pill, with no solid fill. The blur comes from the band behind, so the control has
 * none of its own. With Reduce Transparency it is a solid tonal fill.
 *
 * With [hazeState] (the search field, where the band is weakest) the control blurs what is behind it by itself, under an
 * even surface tint ([ownGlassTint]) that keeps its text readable over anything. Without blur (Android 11 and lower,
 * Reduce Transparency) that surface is solid.
 *
 * The gloss and the rim lie under the content: over it they bleach the icon and the text.
 */
@Composable
internal fun Modifier.glassSurface(shape: Shape, hazeState: HazeState? = null): Modifier {
    val colors = MaterialTheme.colorScheme
    val apple = isApplePlatform
    val dark = LocalDarkTheme.current
    val solid = rememberReduceTransparency()
    val tint = if (apple) colors.onSurface.copy(alpha = 0.09f) else colors.secondaryContainer.copy(alpha = 0.62f)
    val solidColor = when {
        hazeState != null -> colors.surfaceContainerHigh
        apple -> colors.surfaceContainerHighest
        else -> colors.secondaryContainer
    }
    val highlight = if (dark) 0.20f else 0.50f
    val rim = glassRim(colors, dark)
    val fill = when {
        solid -> Modifier.background(solidColor)
        hazeState != null -> {
            val style = remember(colors) { ownGlassStyle(colors) }
            Modifier.hazeBlur(HazeInput.Sources(hazeState), style = style)
        }
        else -> Modifier.background(tint)
    }
    return this
        .barShadow(shape)
        .clip(shape)
        .then(fill)
        .drawBehind {
            if (!solid && hazeState == null) {
                drawRect(
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.42f * highlight / 0.5f), Color.Transparent),
                        center = Offset(size.width * 0.2f, 0f),
                        radius = size.width * 0.6f,
                    ),
                )
            }
            val line = 1.dp.toPx()
            val inner: Outline = shape.createOutline(Size(size.width - line, size.height - line), layoutDirection, this)
            translate(line / 2f, line / 2f) {
                drawOutline(outline = inner, color = rim, style = Stroke(line))
                // Light from above. In the light theme white would only wipe the rim out.
                if (dark && !solid) {
                    drawOutline(
                        outline = inner,
                        brush = Brush.verticalGradient(0f to Color.White.copy(alpha = highlight), 0.35f to Color.Transparent),
                        style = Stroke(line),
                    )
                }
            }
        }
}

/** The shadow of what floats over the page: the glass and the create button. */
@Composable
internal fun Modifier.barShadow(shape: Shape): Modifier {
    val alpha = if (LocalDarkTheme.current) 0.45f else 0.14f
    return shadowAround(shape, Shadow(radius = 10.dp, color = Color.Black.copy(alpha = alpha), offset = DpOffset(0.dp, 3.dp)))
}

/** The thin line around the glass: white is lost on a light surface, so the light theme takes the outline colour. */
internal fun glassRim(colors: ColorScheme, dark: Boolean): Color =
    if (dark) Color.White.copy(alpha = 0.16f) else colors.outline.copy(alpha = 0.45f)

/** What lies over the blur of a control with its own: so much of the surface that text on it is readable over any colour. */
internal fun ownGlassTint(colors: ColorScheme): Color = colors.surfaceContainerHigh.copy(alpha = OwnGlassAlpha)

private fun ownGlassStyle(colors: ColorScheme): HazeBlurStyle = HazeBlurStyle {
    blurRadius(OwnGlassBlur)
    noiseFactor(0f)
    backgroundColor(colors.surface)
    colorEffects(listOf(HazeColorEffect.tint(ownGlassTint(colors))))
    fallbackColorEffect(HazeColorEffect.tint(colors.surfaceContainerHigh))
}

private const val OwnGlassAlpha = 0.84f

/** A letter of a name is about 12 dp: with less its shape stays. */
internal val OwnGlassBlur = 24.dp

/**
 * A drop shadow that leaves the inside of [shape] empty, as a CSS box-shadow does. `Modifier.dropShadow` paints under the
 * whole shape, and glass has no solid fill to hide that: it turns dark grey.
 */
private fun Modifier.shadowAround(shape: Shape, shadow: Shadow): Modifier = drawWithCache {
    val painter = obtainShadowContext().createDropShadowPainter(shape, shadow)
    val inside = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    onDrawBehind {
        clipPath(inside, ClipOp.Difference) {
            with(painter) { draw(size) }
        }
    }
}
