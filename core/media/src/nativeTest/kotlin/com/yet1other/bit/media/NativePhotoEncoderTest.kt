package com.yet1other.bit.media

import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.photo.PhotoEncoder
import com.yet1other.bit.domain.photo.PhotoResult
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.createGraph
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFURLRef
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.kCGColorSpaceDisplayP3
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSURL
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithURL
import platform.ImageIO.CGImageDestinationFinalize

/** Real encodes by ImageIO, through the bindings, of pictures the test draws itself. */
@OptIn(ExperimentalForeignApi::class, ExperimentalUnsignedTypes::class)
class NativePhotoEncoderTest {
    private val folder =
        Path(SystemTemporaryDirectory, "native-photo-encoder-test").also { SystemFileSystem.createDirectories(it) }
    private val encoder = createGraph<MediaGraph>().encoder

    @AfterTest
    fun cleanUp() {
        SystemFileSystem.list(folder).forEach { SystemFileSystem.delete(it) }
        SystemFileSystem.delete(folder)
    }

    private fun file(name: String, bytes: ByteArray): String =
        Path(folder, name).also { path -> SystemFileSystem.sink(path).buffered().use { it.write(bytes) } }.toString()

    private fun bytesOf(path: String) = SystemFileSystem.source(Path(path)).buffered().use { it.readByteArray() }

    /** A file of [type] with [colour] (0xAARRGGBB, not multiplied) at each place, written by ImageIO. */
    private fun drawn(
        name: String,
        type: String,
        width: Int,
        height: Int,
        space: CFStringRef? = kCGColorSpaceSRGB,
        colour: (x: Int, y: Int) -> Int,
    ): String {
        val bytes = UByteArray(width * height * 4)
        for (i in 0 until width * height) {
            val argb = colour(i % width, i / width)
            val alpha = argb ushr 24
            for (c in 0..2) bytes[4 * i + c] = ((argb shr (16 - 8 * c) and 0xFF) * alpha / 255).toUByte()
            bytes[4 * i + 3] = alpha.toUByte()
        }
        val path = Path(folder, name).toString()
        bytes.usePinned { pinned ->
            val colours = CGColorSpaceCreateWithName(space)
            val context =
                CGBitmapContextCreate(
                    pinned.addressOf(0),
                    width.toULong(),
                    height.toULong(),
                    8u,
                    (width * 4).toULong(),
                    colours,
                    CGImageAlphaInfo.kCGImageAlphaPremultipliedLast.value,
                )
            val image = CGBitmapContextCreateImage(context)
            @Suppress("UNCHECKED_CAST") val url = CFBridgingRetain(NSURL.fileURLWithPath(path)) as CFURLRef
            @Suppress("UNCHECKED_CAST") val uti = CFBridgingRetain(type) as CFStringRef
            val destination = assertNotNull(CGImageDestinationCreateWithURL(url, uti, 1u, null), type)
            CGImageDestinationAddImage(destination, image, null)
            assertTrue(CGImageDestinationFinalize(destination), type)
            CFRelease(destination)
            CFRelease(uti)
            CFRelease(url)
            CGImageRelease(image)
            CGContextRelease(context)
            CFRelease(colours)
        }
        return path
    }

    private suspend fun encoded(path: String): Photo {
        val before = bytesOf(path)
        val photo = assertIs<PhotoResult.Done>(encoder.encode(path)).photo
        assertTrue(before.contentEquals(bytesOf(path)), "the picked file is not changed")
        assertNotNull(JpegCheck.sizeOf(photo.jpeg)).let {
            assertEquals(photo.width to photo.height, it.width to it.height)
        }
        assertNotNull(Blurhash.decode(photo.blurhash, 8, 8))
        return photo
    }

    /** The colour at a place given as parts of the sides. */
    private fun Photo.at(x: Double, y: Double): Int {
        val pixels =
            assertNotNull(NativePictureReader().read(file("result.jpg", jpeg), Photo.MAX_SIDE)).use { it.pixels() }
        assertEquals(width to height, pixels.width to pixels.height)
        return pixels.argb[(y * height).toInt() * width + (x * width).toInt()]
    }

    private fun assertNear(expected: Int, seen: Int, what: String) =
        assertTrue(
            listOf(16, 8, 0).all { abs((expected shr it and 0xFF) - (seen shr it and 0xFF)) <= 8 },
            "$what: ${expected.toUInt().toString(16)}, was ${seen.toUInt().toString(16)}",
        )

    @Test
    fun a_picture_is_turned_upright_and_keeps_nothing_of_its_exif() = runTest {
        // Orientation 6: the first row of the file is the right side of the picture.
        val plain = bytesOf(drawn("plain.jpg", "public.jpeg", 1_600, 1_200) { _, y -> if (y < 600) RED else BLUE })
        val clean = assertNotNull(stripped(plain))
        val path = file("exif.jpg", SampleJpegs.withHeader(clean, SampleJpegs.exif(6)))
        assertTrue(bytesOf(path).contains(SampleJpegs.PLACE) && bytesOf(path).contains("Exif"), "the case")

        val photo = encoded(path)

        assertEquals(960 to 1_280, photo.width to photo.height)
        assertNear(RED, photo.at(0.9, 0.5), "right")
        assertNear(BLUE, photo.at(0.1, 0.5), "left")
        for (trace in listOf(SampleJpegs.PLACE, "Exif", "MM", "ICC_PROFILE", "http")) assertFalse(
            photo.jpeg.contains(trace),
            trace,
        )
    }

    @Test
    fun transparent_parts_become_white() = runTest {
        val path =
            drawn("clear.png", "public.png", 300, 200) { x, _ ->
                if (x < 100) 0 else if (x < 200) BLUE else (0x80 shl 24) or (RED and 0xFFFFFF)
            }

        val photo = encoded(path)

        assertEquals(300 to 200, photo.width to photo.height, "not made larger")
        assertNear(-1, photo.at(0.1, 0.5), "clear")
        assertNear(BLUE, photo.at(0.5, 0.5), "opaque")
        assertNear(0xFFEF8F8F.toInt(), photo.at(0.9, 0.5), "half clear")
    }

    @Test
    fun a_noisy_picture_of_twelve_megapixels_fits() = runTest {
        val random = Random(12)
        val photo =
            encoded(drawn("noise.jpg", "public.jpeg", 4_000, 3_000) { _, _ -> random.nextInt() or (0xFF shl 24) })

        assertTrue(photo.jpeg.size <= Photo.MAX_BYTES, "${photo.jpeg.size}")
        println("Noise of 12 MP: ${photo.width} x ${photo.height}, ${photo.jpeg.size} B")
    }

    /** The profile goes, so the colours must be those of sRGB: 114, 180, 65 and not the numbers of the file. */
    @Test
    fun the_colours_of_a_wide_picture_are_turned_into_srgb() = runTest {
        val path = drawn("wide.png", "public.png", 100, 100, kCGColorSpaceDisplayP3) { _, _ -> 0xFF80B34D.toInt() }
        assertNear(0xFF72B441.toInt(), encoded(path).at(0.5, 0.5), "sRGB")
    }

    @Test
    fun heic_and_webp_become_jpeg() = runTest {
        assertNear(RED, encoded(drawn("a.heic", "public.heic", 640, 480) { _, _ -> RED }).at(0.5, 0.5), "HEIC")
        assertEquals(40 to 20, encoded(file("a.webp", SampleJpegs.WEBP)).let { it.width to it.height })
    }

    @Test
    fun a_very_long_picture_keeps_a_pixel() = runTest {
        assertEquals(
            1_280 to 1,
            encoded(drawn("line.png", "public.png", 10_000, 3) { _, _ -> RED }).let { it.width to it.height },
        )
    }

    @Test
    fun what_is_no_picture_is_unreadable() = runTest {
        val good = bytesOf(drawn("good.jpg", "public.jpeg", 800, 600) { x, y -> (0xFF shl 24) or (x * y) })
        val bad =
            mapOf(
                "text" to "no picture at all".encodeToByteArray(),
                "empty" to ByteArray(0),
                "noise" to Random(1).nextBytes(10_000),
                "a header" to good.copyOf(300),
            )
        for ((what, bytes) in bad) assertEquals(PhotoResult.Unreadable, encoder.encode(file("bad", bytes)), what)
        for (path in listOf(Path(folder, "missing").toString(), folder.toString(), "")) assertEquals(
            PhotoResult.Unreadable,
            encoder.encode(path),
            path,
        )
    }

    /** ImageIO shows what is there. What matters: no crash, and still nothing but a picture. */
    @Test
    fun a_file_that_ends_too_early_is_clean_or_unreadable() = runTest {
        for (type in listOf("public.jpeg", "public.png", "public.heic")) {
            val good = bytesOf(drawn("good", type, 800, 600) { x, y -> (0xFF shl 24) or (x * y) })
            for (tenth in 1..9) {
                val result = encoder.encode(file("cut", good.copyOf(good.size * tenth / 10)))
                if (result is PhotoResult.Done) assertNotNull(JpegCheck.sizeOf(result.photo.jpeg), "$type $tenth")
            }
        }
    }

    /** A PNG of 60 000 x 60 000 px in some bytes: its header is enough to refuse it. */
    @Test
    fun a_picture_that_would_fill_the_memory_is_refused() = runTest {
        val png = bytesOf(drawn("small.png", "public.png", 10, 10) { _, _ -> RED })
        for (side in listOf(16, 20)) {
            png[side + 2] = 0xEA.toByte()
            png[side + 3] = 0x60
        }
        crc(png, 12, 29).let { crc -> for (i in 0..3) png[29 + i] = (crc shr (24 - 8 * i)).toByte() }
        assertEquals(PhotoResult.Unreadable, encoder.encode(file("bomb.png", png)))
    }

    private fun crc(bytes: ByteArray, from: Int, to: Int): Int {
        var crc = -1
        for (i in from until to) {
            crc = crc xor (bytes[i].toInt() and 0xFF)
            repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xEDB88320.toInt() else crc ushr 1 }
        }
        return crc.inv()
    }

    private companion object {
        val RED = 0xFFE02020.toInt()
        val BLUE = 0xFF2020E0.toInt()
    }
}

@DependencyGraph(AppScope::class)
internal interface MediaGraph {
    val encoder: PhotoEncoder
}
