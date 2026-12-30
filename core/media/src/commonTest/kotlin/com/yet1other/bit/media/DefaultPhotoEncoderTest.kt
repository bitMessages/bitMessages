package com.yet1other.bit.media

import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.photo.PhotoResult
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * The steps and what may leave, with a codec that writes a sample. The phones' own codecs: NativePhotoEncoderTest and a
 * device check.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultPhotoEncoderTest {
    private val asked = mutableListOf<String>()
    private var open = 0

    /** What the codec writes for a side and a quality. */
    private var write: (side: Int, quality: Int) -> ByteArray? = { _, _ -> SampleJpegs.BASELINE }

    private inner class FakePicture(override val width: Int, override val height: Int) : Picture {
        private var closed = false

        init {
            open++
        }

        override fun smaller(maxSide: Int): Picture = fitted(width, height, maxSide).let { (w, h) -> FakePicture(w, h) }

        override fun jpeg(quality: Int): ByteArray? {
            check(!closed)
            asked += "$width x $height q$quality"
            return write(maxOf(width, height), quality)
        }

        override fun pixels(): Pixels {
            check(!closed)
            assertTrue(maxOf(width, height) <= DefaultPhotoEncoder.BLUR_SIDE)
            return Pixels(width, height, IntArray(width * height))
        }

        override fun close() {
            if (!closed) open--
            closed = true
        }
    }

    private fun TestScope.encoder(reader: PictureReader) =
        DefaultPhotoEncoder(reader, StandardTestDispatcher(testScheduler))

    private fun TestScope.encoder(width: Int, height: Int) = encoder { _, maxSide ->
        fitted(width, height, maxSide).let { (w, h) -> FakePicture(w, h) }
    }

    /** A good file of exactly [size] bytes: more data in its scan. */
    private fun ofSize(size: Int) =
        SampleJpegs.BASELINE.let { it.copyOf(it.size - 2) + ByteArray(size - it.size) + it.takeLast(2) }

    @Test
    fun aPictureThatFitsAtOnceIsWrittenOnce() = runTest {
        write = { _, _ -> SampleJpegs.withHeader(SampleJpegs.BASELINE, SampleJpegs.exif(6)) }

        val photo = assertIs<PhotoResult.Done>(encoder(4_000, 3_000).encode("a")).photo

        assertEquals(listOf("1280 x 960 q80"), asked)
        assertContentEquals(SampleJpegs.BASELINE, photo.jpeg, "without what the phone added")
        assertEquals(24 to 16, photo.width to photo.height, "what the file says")
        assertNotNull(Blurhash.decode(photo.blurhash, 8, 8))
        assertEquals(0, open, "every picture is closed")
    }

    @Test
    fun theQualityGoesDownFirstThenTheSide() = runTest {
        write = { side, quality ->
            if (side == 800 && quality == 60) ofSize(Photo.MAX_BYTES) else ofSize(Photo.MAX_BYTES + 1)
        }

        val photo = assertIs<PhotoResult.Done>(encoder(3_000, 4_000).encode("a")).photo

        assertEquals(Photo.MAX_BYTES, photo.jpeg.size)
        val all =
            listOf("960 x 1280", "768 x 1024", "600 x 800").flatMap { size ->
                listOf(80, 70, 60, 50).map { "$size q$it" }
            }
        assertEquals(all.dropLast(1), asked)
        assertEquals(0, open)
    }

    @Test
    fun aPictureThatNeverFitsIsNotSent() = runTest {
        write = { _, _ -> ofSize(Photo.MAX_BYTES + 1) }
        assertEquals(PhotoResult.Unreadable, encoder(500, 400).encode("a"))
        assertEquals(
            setOf("500 x 400"),
            asked.map { it.substringBefore(" q") }.toSet(),
            "a small one is never made larger",
        )
        assertEquals(0, open)
    }

    @Test
    fun whatTheCheckRefusesIsNotSent() = runTest {
        val extended =
            SampleJpegs.BASELINE.copyOf().also { jpeg ->
                jpeg[jpeg.indices.first { jpeg[it] == 0xFF.toByte() && jpeg[it + 1] == 0xC0.toByte() } + 1] =
                    0xC1.toByte()
            }
        for (bad in
            listOf(extended, ByteArray(0), byteArrayOf(-1), ByteArray(100), SampleJpegs.BASELINE.copyOf(300), null)) {
            write = { _, _ -> bad }
            assertEquals(PhotoResult.Unreadable, encoder(500, 400).encode("a"))
        }
        assertEquals(0, open)
    }

    @Test
    fun everyFailureIsUnreadableAndTheNextPictureWorks() = runTest {
        for (failure in listOf(IllegalStateException("no codec"), Error("out of memory"))) {
            assertEquals(PhotoResult.Unreadable, encoder { _, _ -> throw failure }.encode("a"))
            write = { _, _ -> throw failure }
            assertEquals(PhotoResult.Unreadable, encoder(500, 400).encode("a"))
        }
        assertEquals(PhotoResult.Unreadable, encoder { _, _ -> null }.encode("a"))
        assertEquals(0, open)
        write = { _, _ -> SampleJpegs.BASELINE }
        assertIs<PhotoResult.Done>(encoder(500, 400).encode("a"))
    }

    /** The chat closes while an album is encoded: nothing more is done, and it is no failure of the picture. */
    @Test
    fun aCancelledCallStopsBetweenTheSteps() = runTest {
        val encoder = encoder(500, 400)
        val call = async { encoder.encode("a") }
        write = { _, _ -> ofSize(Photo.MAX_BYTES + 1).also { call.cancel() } }
        runCurrent()
        assertTrue(call.isCancelled)
        assertEquals(1, asked.size)
        assertEquals(0, open)
    }

    @Test
    fun anExtremeShapeKeepsAPixel() {
        assertEquals(1_280 to 1, fitted(200_000, 10, 1_280))
        assertEquals(1 to 800, fitted(1, 1_280, 800))
        assertEquals(30 to 20, fitted(30, 20, 1_280))
        assertEquals(1_280 to 960, fitted(65_535, 49_151, 1_280))
    }

    @Test
    fun strippingLeavesOnlyThePictureAndAnyBytesAreReadSafely() {
        val jpeg = SampleJpegs.PROGRESSIVE
        val full =
            SampleJpegs.withHeader(
                jpeg,
                SampleJpegs.exif(1) +
                    SampleJpegs.segment(0xE2, ByteArray(500)) +
                    SampleJpegs.segment(0xFE, "me".encodeToByteArray()),
            )
        assertContentEquals(jpeg, stripped(full + full), "the second picture too")
        for (size in 0 until jpeg.size) assertNull(stripped(jpeg.copyOf(size)))
        val random = kotlin.random.Random(49)
        repeat(20_000) {
            val bytes = full.copyOf()
            repeat(3) { bytes[random.nextInt(bytes.size)] = random.nextInt().toByte() }
            stripped(bytes)
        }
    }
}
