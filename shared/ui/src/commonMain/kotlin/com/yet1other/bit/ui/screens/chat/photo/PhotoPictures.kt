package com.yet1other.bit.ui.screens.chat.photo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.media.Blurhash
import com.yet1other.bit.ui.common.decodePhoto
import com.yet1other.bit.ui.common.imageOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * The pictures of one open chat: [read] gives a photo's JPEG, decoded off the main thread at the size it is shown, two
 * at a time. The last ones shown stay in memory up to [maxBytes], and all of them go with the chat. Main thread only.
 */
internal class PhotoPictures(
    private val maxBytes: Int = 32 * 1024 * 1024,
    private val work: CoroutineDispatcher = Dispatchers.Default,
    private val decode: (jpeg: ByteArray, size: IntSize) -> ImageBitmap? = { jpeg, size ->
        decodePhoto(jpeg, size.width, size.height)
    },
    private val read: suspend (MessageKey) -> ByteArray?,
) {
    private data class Shown(val key: MessageKey, val size: IntSize)

    /** The one that was not shown for the longest time is first. */
    private val pictures = LinkedHashMap<Shown, ImageBitmap>()
    private var bytes = 0
    private val decoding = Semaphore(2)

    /** The picture when it is in memory. */
    fun ready(key: MessageKey, size: IntSize): ImageBitmap? {
        val shown = Shown(key, size)
        return pictures.remove(shown)?.also { pictures[shown] = it }
    }

    /** Null when there is none to show: it is not here, or cannot be read. */
    suspend fun load(key: MessageKey, size: IntSize): ImageBitmap? {
        ready(key, size)?.let {
            return it
        }
        val picture =
            decoding.withPermit {
                val jpeg = read(key) ?: return null
                withContext(work) { decode(jpeg, size) }
            } ?: return null
        pictures.put(Shown(key, size), picture)?.let { bytes -= it.weight }
        bytes += picture.weight
        while (bytes > maxBytes && pictures.size > 1) {
            val oldest = pictures.keys.first()
            pictures.remove(oldest)?.let { bytes -= it.weight }
        }
        return picture
    }

    private val ImageBitmap.weight: Int
        get() = width * height * 4
}

/** Null where photos show their blurred picture only (previews). */
internal val LocalPhotoPictures = staticCompositionLocalOf<PhotoPictures?> { null }

internal sealed interface Picture {
    data object Loading : Picture

    data object Missing : Picture

    /** [wasReady]: it was in memory. */
    class Here(val image: ImageBitmap, val wasReady: Boolean) : Picture
}

/** [wanted] false: the photo is covered, not all here or broken, and nothing is read. */
@Composable
internal fun rememberPicture(key: MessageKey, size: IntSize, wanted: Boolean): Picture {
    val pictures = LocalPhotoPictures.current
    if (!wanted || pictures == null) return Picture.Loading
    var picture by
        remember(key, size, pictures) {
            mutableStateOf(pictures.ready(key, size)?.let { Picture.Here(it, wasReady = true) } ?: Picture.Loading)
        }
    LaunchedEffect(key, size, pictures) {
        if (picture !is Picture.Here)
            picture = pictures.load(key, size)?.let { Picture.Here(it, wasReady = false) } ?: Picture.Missing
    }
    return picture
}

/** The blurred picture of a [blurhash], small: it is drawn larger. Null when it is none. */
@Composable
internal fun rememberBlur(blurhash: String, width: Int, height: Int): ImageBitmap? =
    remember(blurhash, width, height) {
        val longer = maxOf(width, height).coerceAtLeast(1)
        fun side(of: Int) = (of.toLong() * BLUR_SIDE / longer).toInt().coerceAtLeast(1)
        Blurhash.decode(blurhash, side(width), side(height))?.let(::imageOf)
    }

private const val BLUR_SIDE = 24
