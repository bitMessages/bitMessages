package com.yet1other.bit.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import dev.zacsweers.metro.Inject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * [ImageDecoder] (every Android we support has it) turns a picture upright by its EXIF and reads JPEG, PNG, WebP and
 * HEIC straight to the size asked for. A file that ends too early throws.
 */
@Inject
internal class AndroidPictureReader : PictureReader {
    override fun read(path: String, maxSide: Int): Picture {
        val decoded =
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                require(width.toLong() * height <= DefaultPhotoEncoder.MAX_PIXELS) { "too large" }
                val (toWidth, toHeight) = fitted(width, height, maxSide)
                decoder.setTargetSize(toWidth, toHeight)
                decoder.setTargetColorSpace(SRGB)
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        // A new bitmap, also for an opaque picture: a gain map (HDR) stays behind with the old one and is not written
        // as a second picture.
        try {
            val opaque = Bitmap.createBitmap(decoded.width, decoded.height, Bitmap.Config.ARGB_8888, false, SRGB)
            Canvas(opaque).apply {
                drawColor(Color.WHITE)
                drawBitmap(decoded, 0f, 0f, null)
            }
            return AndroidPicture(opaque)
        } finally {
            decoded.recycle()
        }
    }

    private companion object {
        val SRGB: ColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
    }
}

private class AndroidPicture(private val bitmap: Bitmap) : Picture {
    override val width
        get() = bitmap.width

    override val height
        get() = bitmap.height

    /** By halves first: the filter looks at four pixels only and would skip the others. */
    override fun smaller(maxSide: Int): Picture {
        var from = bitmap
        while (maxOf(from.width, from.height) / 2 >= maxSide) from = from.scaled(maxOf(from.width, from.height) / 2)
        return AndroidPicture(from.scaled(maxSide))
    }

    private fun Bitmap.scaled(maxSide: Int): Bitmap {
        val (toWidth, toHeight) = fitted(width, height, maxSide)
        // The same size gives the same bitmap: two pictures must not share one.
        val result =
            if (toWidth == width && toHeight == height) copy(Bitmap.Config.ARGB_8888, false)
            else Bitmap.createScaledBitmap(this, toWidth, toHeight, true)
        if (this !== bitmap) recycle()
        return result
    }

    override fun jpeg(quality: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        return if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) out.toByteArray() else null
    }

    override fun pixels() =
        Pixels(width, height, IntArray(width * height).also { bitmap.getPixels(it, 0, width, 0, 0, width, height) })

    override fun close() = bitmap.recycle()
}
