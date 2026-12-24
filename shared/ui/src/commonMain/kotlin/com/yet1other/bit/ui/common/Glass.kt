package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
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

/**
 * N6 glass for small controls over a blurred band (the network chip and the search button in the tabs' top row):
 * the same tint, gloss, 1 dp top line and rim as the tab bar's pill, with no solid fill. The blur comes from the band
 * behind, so the control has none of its own. With Reduce Transparency it is a solid tonal fill.
 */
@Composable
internal fun Modifier.glassSurface(shape: Shape): Modifier {
    val colors = MaterialTheme.colorScheme
    val apple = isApplePlatform
    val dark = LocalDarkTheme.current
    val solid = rememberReduceTransparency()
    val tint = if (apple) colors.onSurface.copy(alpha = 0.09f) else colors.secondaryContainer.copy(alpha = 0.62f)
    val solidColor = if (apple) colors.surfaceContainerHighest else colors.secondaryContainer
    val highlight = if (dark) 0.20f else 0.50f
    val shadow = if (dark) 0.45f else 0.14f
    return this
        .shadowAround(shape, Shadow(radius = 10.dp, color = Color.Black.copy(alpha = shadow), offset = DpOffset(0.dp, 3.dp)))
        .clip(shape)
        .background(if (solid) solidColor else tint)
        .drawWithContent {
            drawContent()
            if (solid) return@drawWithContent
            drawRect(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.42f * highlight / 0.5f), Color.Transparent),
                    center = Offset(size.width * 0.2f, 0f),
                    radius = size.width * 0.6f,
                ),
            )
            val line = 1.dp.toPx()
            val inner: Outline = shape.createOutline(Size(size.width - line, size.height - line), layoutDirection, this)
            translate(line / 2f, line / 2f) {
                drawOutline(
                    outline = inner,
                    brush = Brush.verticalGradient(0f to Color.White.copy(alpha = highlight), 0.35f to Color.Transparent),
                    style = Stroke(line),
                )
            }
            drawOutline(
                outline = shape.createOutline(size, layoutDirection, this),
                color = Color.White.copy(alpha = 0.30f),
                style = Stroke(0.5.dp.toPx()),
            )
        }
}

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
