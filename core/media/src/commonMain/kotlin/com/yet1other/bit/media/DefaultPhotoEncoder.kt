package com.yet1other.bit.media

import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.photo.PhotoEncoder
import com.yet1other.bit.domain.photo.PhotoResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The phone's own picture codecs. Any function may throw. */
internal fun interface PictureReader {
    /**
     * The picture at [path] upright, in sRGB, on white, its longest side at most [maxSide], and never larger than it
     * is; null: none.
     */
    fun read(path: String, maxSide: Int): Picture?
}

/** A decoded picture; its memory is held until [close]. */
internal interface Picture : AutoCloseable {
    val width: Int
    val height: Int

    /** A new one, the longest side [maxSide]. */
    fun smaller(maxSide: Int): Picture

    /** As the phone writes it, with whatever it adds. [quality] 1..100. */
    fun jpeg(quality: Int): ByteArray?

    fun pixels(): Pixels
}

/**
 * The steps of ADR-049 §2: quality down first, then the side. One picture at a time, for an album would hold ten of
 * them in memory. The file that leaves has gone through [stripped] and [JpegCheck], so nothing depends on what a phone
 * writes into it.
 */
internal class DefaultPhotoEncoder(private val reader: PictureReader, private val dispatcher: CoroutineDispatcher) :
    PhotoEncoder {
    private val turn = Mutex()

    override suspend fun encode(path: String): PhotoResult = turn.withLock {
        withContext(dispatcher) {
            try {
                photo(path)?.let(PhotoResult::Done) ?: PhotoResult.Unreadable
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) { // also out of memory
                // The kind only: a message can have the path or a name in it.
                Log.w(TAG, "a picture could not be encoded: ${e::class.simpleName}")
                PhotoResult.Unreadable
            }
        }
    }

    private suspend fun photo(path: String): Photo? {
        var picture = reader.read(path, SIDES.first()) ?: return null
        try {
            for (side in SIDES) {
                if (maxOf(picture.width, picture.height) > side) picture = picture.use { it.smaller(side) }
                for (quality in QUALITIES) {
                    currentCoroutineContext().ensureActive()
                    val jpeg = picture.jpeg(quality)?.let(::stripped) ?: return null
                    if (jpeg.size > Photo.MAX_BYTES) continue
                    val size = JpegCheck.sizeOf(jpeg) ?: return null
                    return Photo(jpeg, size.width, size.height, blurhash(picture))
                }
            }
            return null
        } finally {
            picture.close()
        }
    }

    private fun blurhash(picture: Picture): String =
        if (maxOf(picture.width, picture.height) <= BLUR_SIDE) Blurhash.encode(picture.pixels())
        else picture.smaller(BLUR_SIDE).use { Blurhash.encode(it.pixels()) }

    internal companion object {
        val SIDES = listOf(Photo.MAX_SIDE, 1_024, 800)
        val QUALITIES = listOf(80, 70, 60, 50)

        /** Enough for a blur of four waves. */
        const val BLUR_SIDE = 64

        /**
         * The largest picture that is read at all: the 200 megapixels of a phone camera and a little more. Some kinds
         * cannot be read by parts (an interlaced PNG), and what takes gigabytes ends the app, not the call.
         */
        const val MAX_PIXELS = 220_000_000L

        private const val TAG = "Photo"
    }
}

/** The sides of [width] x [height] with the longest one at most [maxSide], none below 1. */
internal fun fitted(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
    val longest = maxOf(width, height)
    if (longest <= maxSide) return width to height
    fun scaled(side: Int) = ((side.toLong() * maxSide + longest / 2) / longest).toInt().coerceAtLeast(1)
    return scaled(width) to scaled(height)
}
