package com.yet1other.bit.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import com.yet1other.bit.resources.LocalDarkTheme
import com.yet1other.bit.resources.LocalPureBlack
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.wall_gradient_lines
import kotlin.math.ceil
import org.jetbrains.compose.resources.vectorResource

/**
 * The gradient background: a [FreeformGradient] under a repeated line drawing. [step] is where the gradient's points
 * are; it is read while drawing, so a moving gradient redraws this picture and recomposes nothing. [tile] is the same
 * size as for the other repeated backgrounds; the drawing is larger than that, so that its repeat is hard to see.
 */
@Composable
internal fun GradientWallpaper(step: () -> Float, tile: Dp, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    val pureBlack = LocalPureBlack.current
    val colors = remember(scheme, dark, pureBlack) { gradientWallColors(scheme, dark, pureBlack) }
    val gradient = remember(colors) { FreeformGradient(colors.points) }
    val drawing = vectorResource(Res.drawable.wall_gradient_lines)
    val cell =
        with(LocalDensity.current) {
            val width = tile * TILE_WIDTH
            IntSize(width.roundToPx(), (width * (drawing.viewportHeight / drawing.viewportWidth)).roundToPx())
        }
    val mask =
        remember(drawing, cell, colors.lines, colors.throughLines) {
            coverMasks.getOrMake(MaskKey(cell, colors.lines, colors.throughLines)) {
                coverMask(drawing, cell, colors.lines, colors.throughLines)
            }
        }
    val cover = remember(colors) { ColorFilter.tint(colors.cover) }
    // The last tiles reach past the edges.
    Canvas(modifier.clipToBounds()) {
        val whole = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt())
        drawImage(gradient.imageAt(step()), dstSize = whole)
        for (top in 0 until whole.height step cell.height) {
            for (left in 0 until whole.width step cell.width) {
                drawImage(mask, topLeft = Offset(left.toFloat(), top.toFloat()), colorFilter = cover)
            }
        }
    }
}

/** What a mask depends on. Its colour is given only as it is drawn, so palettes share one. */
private data class MaskKey(val size: IntSize, val lines: Float, val throughLines: Boolean)

/**
 * A mask is hundreds of lines drawn on the main thread, so the last ones stay for the next chat that opens: the size of
 * a chat and the smaller one of the settings.
 */
private val coverMasks = RecentlyUsed<MaskKey, ImageBitmap>(limit = 2)

/**
 * How much of the cover colour each pixel of one tile gets: [lines] on the drawing's lines and nothing beside them, or
 * with [throughLines] everything beside them and [lines] less on them. Drawn once, so a frame costs two pictures.
 */
private fun coverMask(drawing: ImageVector, size: IntSize, lines: Float, throughLines: Boolean): ImageBitmap {
    val mask = ImageBitmap(size.width, size.height, ImageBitmapConfig.Alpha8)
    val paths = drawing.root.filterIsInstance<VectorPath>()
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, GraphicsCanvas(mask), size.toSize()) {
        if (throughLines) drawRect(Color.Black)
        scale(size.width / drawing.viewportWidth, size.height / drawing.viewportHeight, pivot = Offset.Zero) {
            paths.forEach { path ->
                drawPath(
                    path = path.pathData.toPath(),
                    color = Color.Black,
                    alpha = lines,
                    style = Stroke(path.strokeLineWidth, cap = path.strokeLineCap, join = path.strokeLineJoin),
                    blendMode = if (throughLines) BlendMode.DstOut else BlendMode.SrcOver,
                )
            }
        }
    }
    return mask
}

/** The drawing's width: 400 dp behind a chat, where [ChatWallpaper]'s tile is 300 dp. */
private const val TILE_WIDTH = 4f / 3
