package com.yet1other.bit.media

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JpegCheckTest {
    private val good = listOf(SampleJpegs.BASELINE, SampleJpegs.PROGRESSIVE, SampleJpegs.GRAY)

    /** Where the segments of a sample start, by their second byte. */
    private fun ByteArray.find(marker: Int) = indices.first {
        this[it] == 0xFF.toByte() && this[it + 1] == marker.toByte()
    }

    private fun ByteArray.with(index: Int, value: Int) = copyOf().also { it[index] = value.toByte() }

    private fun ByteArray.insert(index: Int, bytes: ByteArray) = copyOf(index) + bytes + copyOfRange(index, size)

    private fun refused(jpeg: ByteArray, why: String) = assertNull(JpegCheck.sizeOf(jpeg), why)

    @Test
    fun aPictureAndNothingElseGivesItsSize() = good.forEach { jpeg ->
        assertEquals(24 to 16, assertNotNull(JpegCheck.sizeOf(jpeg)).let { it.width to it.height })
        val noJfif = jpeg.copyOf(2) + jpeg.copyOfRange(SampleJpegs.HEADER, jpeg.size)
        assertNotNull(JpegCheck.sizeOf(noJfif), "the JFIF header is allowed, not needed")
    }

    @Test
    fun everySegmentThatIsNotOnTheListIsRefused() = good.forEach { jpeg ->
        refused(SampleJpegs.withHeader(jpeg, SampleJpegs.exif(6)), "EXIF")
        val allowed = setOf(0xC0, 0xC2, 0xC4, 0xDA, 0xDB, 0xDD) // looked at below; 0xDD of two bytes is one
        for (marker in 0..0xFF) {
            if (marker !in allowed)
                refused(
                    SampleJpegs.withHeader(jpeg, SampleJpegs.segment(marker, byteArrayOf(1, 2))),
                    "0x${marker.toString(16)}",
                )
        }
        for (marker in 0..0xFF) {
            val isData = marker == 0 || marker in 0xD0..0xD7 // part of the scan before it
            if (!isData && marker != 0xDD)
                refused(
                    jpeg.insert(jpeg.size - 2, SampleJpegs.segment(marker, byteArrayOf(1, 2))),
                    "after the scan: 0x${marker.toString(16)}",
                )
        }
    }

    @Test
    fun anyByteAfterTheEndIsRefused() = good.forEach { jpeg ->
        refused(jpeg + 0, "one byte")
        refused(jpeg + jpeg, "a second picture")
        refused(jpeg + byteArrayOf(-1, 0xD9.toByte()), "a second end")
    }

    @Test
    fun onlyAPlainJfifHeaderAtTheStartIsAllowed() {
        val jpeg = SampleJpegs.BASELINE
        val header = jpeg.copyOfRange(2, SampleJpegs.HEADER)
        refused(SampleJpegs.withHeader(jpeg, header), "twice")
        refused(jpeg.with(18, 1).with(19, 1).insert(20, ByteArray(3)).with(5, 19), "a thumbnail of one pixel")
        refused(jpeg.insert(20, ByteArray(3)).with(5, 19), "bytes behind it")
        refused(jpeg.with(9, 'X'.code), "JFXX, which holds a thumbnail")
        refused(jpeg.with(11, 2), "a version nobody made")
        val tables = jpeg.find(JpegMarker.BASELINE)
        refused(jpeg.copyOf(2) + jpeg.copyOfRange(20, tables) + header + jpeg.copyOfRange(tables, jpeg.size), "later")
    }

    @Test
    fun tablesHoldNothingButTables() {
        val jpeg = SampleJpegs.BASELINE
        for (marker in listOf(JpegMarker.QUANTIZATION, JpegMarker.HUFFMAN)) {
            val at = jpeg.find(marker)
            val length = jpeg[at + 3].toInt() and 0xFF
            refused(
                jpeg.insert(at + 2 + length, byteArrayOf(0x55)).with(at + 3, length + 1),
                "a byte behind table $marker",
            )
            refused(jpeg.with(at + 4, 0x44), "no such table $marker")
            refused(SampleJpegs.withHeader(jpeg, SampleJpegs.segment(marker, ByteArray(0))), "empty $marker")
        }
        refused(
            SampleJpegs.withHeader(jpeg, SampleJpegs.segment(0xDD, ByteArray(3))),
            "a restart interval of three bytes",
        )
        refused(
            SampleJpegs.withHeader(
                jpeg,
                SampleJpegs.segment(0xC4, ByteArray(17) { if (it == 0) 0 else -1 } + ByteArray(16 * 255)),
            ),
            "4080 codes",
        )
    }

    @Test
    fun aFrameMustBeOneThatAPhoneShows() {
        val jpeg = SampleJpegs.BASELINE
        val frame = jpeg.find(JpegMarker.BASELINE)
        refused(jpeg.with(frame + 1, 0xC1), "extended")
        refused(jpeg.with(frame + 1, 0xC3), "lossless")
        refused(jpeg.with(frame + 4, 12), "12 bits")
        refused(jpeg.with(frame + 6, 0), "height 0")
        refused(jpeg.with(frame + 8, 0), "width 0")
        refused(jpeg.with(frame + 9, 4), "four components")
        refused(jpeg.with(frame + 11, 0x05), "sampling")
        refused(jpeg.with(frame + 13, 1), "two components with one number")
        val end = frame + 2 + 17
        refused(jpeg.insert(end, jpeg.copyOfRange(frame, end)), "two frames")
        refused(jpeg.copyOf(frame) + jpeg.copyOfRange(end, jpeg.size), "none")
        refused(jpeg.copyOf(jpeg.find(JpegMarker.SCAN)) + jpeg.takeLast(2), "no scan")
        val huge = jpeg.with(frame + 5, 0xFF).with(frame + 6, 0xFF).with(frame + 7, 0xFF).with(frame + 8, 0xFF)
        assertEquals(
            65_535 to 65_535,
            JpegCheck.sizeOf(huge)?.let { it.width to it.height },
            "the caller has the limit",
        )
    }

    /** A decoder goes over the whole picture for each scan: some bytes each would keep a phone busy for minutes. */
    @Test
    fun aPictureOfVeryManyScansIsRefused() {
        val jpeg = SampleJpegs.PROGRESSIVE
        val count =
            jpeg.indices.count { it + 1 < jpeg.size && jpeg[it] == 0xFF.toByte() && jpeg[it + 1] == 0xDA.toByte() }
        val scan = SampleJpegs.segment(0xDA, byteArrayOf(1, 1, 0, 1, 1, 0x10)) + byteArrayOf(0)
        fun more(n: Int) = (0 until n).fold(jpeg.copyOf(jpeg.size - 2)) { all, _ -> all + scan } + jpeg.takeLast(2)
        assertNotNull(JpegCheck.sizeOf(more(JpegCheck.MAX_SCANS - count)))
        refused(more(JpegCheck.MAX_SCANS - count + 1), "one more")
    }

    @Test
    fun aFileCutOffAnywhereIsRefused() = good.forEach { jpeg ->
        for (size in 0 until jpeg.size) refused(jpeg.copyOf(size), "$size of ${jpeg.size}")
    }

    @Test
    fun aLengthOfZeroOneOrTheMostIsRefused() = good.forEach { jpeg ->
        var at = 2
        while (true) {
            val marker = jpeg[at + 1].toInt() and 0xFF
            if (marker == JpegMarker.END) break
            for ((high, low) in listOf(0 to 0, 0 to 1, 0 to 2, 0xFF to 0xFF)) {
                refused(jpeg.with(at + 2, high).with(at + 3, low), "0x${marker.toString(16)}: $high $low")
            }
            val end = at + 2 + ((jpeg[at + 2].toInt() and 0xFF) shl 8 or (jpeg[at + 3].toInt() and 0xFF))
            at = if (marker == JpegMarker.SCAN) JpegMarker.endOfScan(jpeg, end) else end
        }
    }

    /** No crash and no end that does not come; what passes says a size a frame can have. */
    @Test
    fun randomChangesNeverCrashIt() {
        val random = Random(49)
        var passed = 0
        repeat(100_000) { round ->
            var bytes = good[round % good.size].copyOf()
            repeat(random.nextInt(1, 5)) { bytes[random.nextInt(bytes.size)] = random.nextInt().toByte() }
            if (random.nextInt(4) == 0)
                bytes = bytes.insert(random.nextInt(bytes.size), random.nextBytes(random.nextInt(1, 40)))
            JpegCheck.sizeOf(bytes)?.let { size ->
                passed++
                assertTrue(size.width in 1..0xFFFF && size.height in 1..0xFFFF)
            }
        }
        assertTrue(passed in 1..99_999, "the case: both ways, $passed")
        repeat(20_000) { JpegCheck.sizeOf(byteArrayOf(-1, 0xD8.toByte()) + random.nextBytes(random.nextInt(200))) }
        JpegCheck.sizeOf(ByteArray(1 shl 20) { -1 })
    }
}
