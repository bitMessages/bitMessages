package com.yet1other.bit.ui.screens.chat.photo

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.unit.IntSize
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.ui.common.MAX_DECODED_SIDE
import com.yet1other.bit.ui.common.coveringSide
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class PhotoPicturesTest {

    private val read = mutableListOf<String>()

    private class Picture(override val width: Int, override val height: Int) : ImageBitmap {
        override val colorSpace: ColorSpace = ColorSpaces.Srgb
        override val config = ImageBitmapConfig.Argb8888
        override val hasAlpha = false

        override fun prepareToDraw() = Unit

        override fun readPixels(
            buffer: IntArray,
            startX: Int,
            startY: Int,
            width: Int,
            height: Int,
            bufferOffset: Int,
            stride: Int,
        ) = Unit
    }

    /** Room for two pictures of 10 x 10. */
    private fun TestScope.pictures(broken: Boolean = false) =
        PhotoPictures(
            maxBytes = 800,
            work = StandardTestDispatcher(testScheduler),
            decode = { _, size -> if (broken) null else Picture(size.width, size.height) },
            read = { key ->
                read += key.value
                byteArrayOf(1).takeIf { key.value != "gone" }
            },
        )

    private val size = IntSize(10, 10)

    @Test
    fun aPictureIsReadOnceAndTheOneNotShownForTheLongestTimeGoesFirst() = runTest {
        val pictures = pictures()
        pictures.load(MessageKey("a"), size)
        pictures.load(MessageKey("b"), size)
        assertNotNull(pictures.load(MessageKey("a"), size))
        assertEquals(listOf("a", "b"), read)

        pictures.load(MessageKey("c"), size)

        assertNotNull(pictures.ready(MessageKey("a"), size))
        assertNull(pictures.ready(MessageKey("b"), size))
    }

    @Test
    fun anotherSizeIsAnotherPicture() = runTest {
        val pictures = pictures()
        pictures.load(MessageKey("a"), size)

        assertNull(pictures.ready(MessageKey("a"), IntSize(5, 5)))
        assertEquals(5, pictures.load(MessageKey("a"), IntSize(5, 5))?.width)
    }

    @Test
    fun whatIsNotHereOrCannotBeReadIsNull() = runTest {
        assertNull(pictures().load(MessageKey("gone"), size))
        assertNull(pictures(broken = true).load(MessageKey("a"), size))
    }

    @Test
    fun aPictureIsDecodedToCoverItsTileAndNeverLargerThanItIs() {
        assertEquals(400, coveringSide(1280, 960, width = 300, height = 300))
        assertEquals(300, coveringSide(960, 1280, width = 200, height = 300))
        assertEquals(100, coveringSide(100, 50, width = 300, height = 300))
        assertEquals(MAX_DECODED_SIDE, coveringSide(4_000, 40, width = 300, height = 300))
    }
}
