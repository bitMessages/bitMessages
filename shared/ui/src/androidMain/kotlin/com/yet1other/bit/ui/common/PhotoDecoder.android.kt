package com.yet1other.bit.ui.common

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.yet1other.bit.media.Pixels
import kotlin.math.max
import kotlin.math.roundToInt

internal actual fun decodePhoto(jpeg: ByteArray, width: Int, height: Int): ImageBitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    val longer = max(options.outWidth, options.outHeight)
    val side = coveringSide(options.outWidth, options.outHeight, width, height)
    // The decoder makes it smaller by powers of two while it reads; the rest is scaled after.
    options.inSampleSize = Integer.highestOneBit((longer / side).coerceAtLeast(1))
    options.inJustDecodeBounds = false
    val read = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options) ?: return null
    val scale = side.toDouble() / max(read.width, read.height)
    if (scale >= 1) return read.asImageBitmap()
    val scaled =
        Bitmap.createScaledBitmap(
            read,
            (read.width * scale).roundToInt().coerceAtLeast(1),
            (read.height * scale).roundToInt().coerceAtLeast(1),
            true,
        )
    if (scaled !== read) read.recycle()
    return scaled.asImageBitmap()
}

internal actual fun imageOf(pixels: Pixels): ImageBitmap =
    Bitmap.createBitmap(pixels.argb, pixels.width, pixels.height, Bitmap.Config.ARGB_8888).asImageBitmap()
