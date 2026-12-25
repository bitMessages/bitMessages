package com.yet1other.bit.ui.common

import androidx.compose.ui.graphics.ImageBitmap
import com.yet1other.bit.media.Pixels
import kotlin.math.ceil
import kotlin.math.max

/**
 * The picture in [jpeg], just large enough to cover [width] x [height] pixels and never larger than it is. Null when it cannot be read.
 * Takes time: never on the main thread.
 */
internal expect fun decodePhoto(jpeg: ByteArray, width: Int, height: Int): ImageBitmap?

internal expect fun imageOf(pixels: Pixels): ImageBitmap

/** The longer side of a picture of [fromWidth] x [fromHeight] once it covers [width] x [height]. */
internal fun coveringSide(fromWidth: Int, fromHeight: Int, width: Int, height: Int): Int {
    val scale = max(width.toDouble() / fromWidth, height.toDouble() / fromHeight).coerceAtMost(1.0)
    return ceil(max(fromWidth, fromHeight) * scale).toInt().coerceIn(1, MAX_DECODED_SIDE)
}

/** A very long picture in a square tile would be decoded much larger than any screen. */
internal const val MAX_DECODED_SIDE = 2_048
