package com.yet1other.bit.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import com.yet1other.bit.media.Pixels
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A gradient without a direction: each of [colors] has a point, and every pixel mixes them by how near their points
 * are. The points stand on one closed loop, evenly apart, and move along it together: a whole number of steps is a
 * place to rest, and after [STOPS] steps everything is back where it was.
 *
 * It is worked out for a small picture that is stretched over the screen, which is as smooth as the gradient itself and
 * needs no shader, so it looks the same on every version of both systems. The picture is kept until the step changes.
 */
internal class FreeformGradient(private val colors: List<Color>) {
    private var shownStep = Float.NaN
    private var shown: ImageBitmap? = null

    fun imageAt(step: Float): ImageBitmap {
        shown?.let { if (step == shownStep) return it }
        return imageOf(pixelsAt(step)).also {
            shown = it
            shownStep = step
        }
    }

    fun pixelsAt(step: Float): Pixels {
        // How near a pixel is to a point falls off as a bell curve, which is the product of one along and one down.
        val across = colors.indices.map { bell(pointX(it, step), WIDTH) }
        val down = colors.indices.map { bell(pointY(it, step), HEIGHT) }
        val argb = colors.map { it.toArgb() }
        val pixels = IntArray(WIDTH * HEIGHT)
        for (y in 0 until HEIGHT) {
            for (x in 0 until WIDTH) {
                var red = 0f
                var green = 0f
                var blue = 0f
                var total = 0f
                for (i in argb.indices) {
                    val near = across[i][x] * down[i][y]
                    red += near * (argb[i] shr 16 and 0xFF)
                    green += near * (argb[i] shr 8 and 0xFF)
                    blue += near * (argb[i] and 0xFF)
                    total += near
                }
                pixels[y * WIDTH + x] =
                    (0xFF shl 24) or
                        ((red / total).roundToInt() shl 16) or
                        ((green / total).roundToInt() shl 8) or
                        (blue / total).roundToInt()
            }
        }
        return Pixels(WIDTH, HEIGHT, pixels)
    }

    private fun bell(center: Float, size: Int): FloatArray =
        FloatArray(size) { index ->
            val distance = (index + 0.5f) / size - center
            exp(-distance * distance / (2 * SPREAD * SPREAD))
        }

    private fun pointX(point: Int, step: Float): Float =
        angle(point, step).let { 0.5f + 0.40f * cos(it) + 0.06f * cos(3 * it) }

    private fun pointY(point: Int, step: Float): Float =
        angle(point, step).let { 0.5f + 0.42f * sin(it) + 0.05f * sin(2 * it) }

    private fun angle(point: Int, step: Float): Float =
        FIRST_ANGLE + (step % STOPS / STOPS + point.toFloat() / colors.size) * 2 * PI.toFloat()

    companion object {
        /** So many steps bring the points round to where they started. */
        const val STOPS = 8
        private const val WIDTH = 48
        private const val HEIGHT = 96
        private const val SPREAD = 0.3f
        private const val FIRST_ANGLE = 0.35f
    }
}
