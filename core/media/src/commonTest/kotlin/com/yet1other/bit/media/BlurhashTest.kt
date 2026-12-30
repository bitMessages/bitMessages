package com.yet1other.bit.media

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BlurhashTest {
    private fun picture(width: Int, height: Int, colour: (x: Int, y: Int) -> Int) =
        Pixels(width, height, IntArray(width * height) { colour(it % width, it / width) })

    private fun IntArray.isNear(other: IntArray, by: Int) = indices.all { i ->
        listOf(16, 8, 0).all { abs((this[i] shr it and 0xFF) - (other[i] shr it and 0xFF)) <= by }
    }

    /**
     * The format, written out: 4 x 3 waves is "L", no amplitude "0", white 0xFFFFFF "TSUA", and "fQ" is no wave (9, 9,
     * 9).
     */
    @Test
    fun oneColourIsItsAverageAndNoWaves() {
        assertEquals("L0TSUA" + "fQ".repeat(11), Blurhash.encode(picture(32, 24) { _, _ -> -1 }))
        assertEquals("L00000" + "fQ".repeat(11), Blurhash.encode(picture(32, 24) { _, _ -> 0xFF shl 24 }))
        assertEquals("T", Blurhash.encode(picture(24, 32) { _, _ -> -1 }).take(1), "3 x 4 when it is higher than wide")
        val red = assertNotNull(Blurhash.decode("00TI:j", 3, 2))
        assertEquals(setOf(0xFFFF0000.toInt()), red.argb.toSet())
    }

    /** The example hash of the public description: what it shows, encoded again, is the same picture. */
    @Test
    fun aHashOfAnotherProgramReadsBackTheSame() {
        val seen = assertNotNull(Blurhash.decode("LEHV6nWB2yk8pyo0adR*.7kCMdnj", 32, 24))
        val again = assertNotNull(Blurhash.decode(Blurhash.encode(seen), 32, 24))
        assertTrue(seen.argb.isNear(again.argb, by = 24))
        assertTrue(seen.argb.toSet().size > 100, "a picture")
    }

    @Test
    fun theBlurHasTheColoursWhereThePictureHasThem() {
        val red = 0xFFE02020.toInt()
        val blue = 0xFF2020E0.toInt()
        for ((width, height) in listOf(64 to 40, 40 to 64)) {
            val hash =
                Blurhash.encode(picture(width, height) { x, y -> if (x < width / 2 == y < height / 2) red else blue })
            assertEquals(28, hash.length)
            assertTrue(hash.all { it.code in 33..126 })
            val blur = assertNotNull(Blurhash.decode(hash, 20, 20))
            fun isRed(x: Int, y: Int) = blur.argb[y * 20 + x].let { (it shr 16 and 0xFF) > (it and 0xFF) }
            assertEquals(
                listOf(true, false, false, true),
                listOf(isRed(3, 3), isRed(16, 3), isRed(3, 16), isRed(16, 16)),
                "$width x $height",
            )
        }
    }

    @Test
    fun extremePicturesHaveAHash() {
        for ((width, height) in listOf(1 to 1, 1 to 64, 64 to 1)) {
            val hash = Blurhash.encode(picture(width, height) { x, y -> if ((x + y) % 2 == 0) -1 else 0 })
            assertNotNull(Blurhash.decode(hash, 8, 8), "$width x $height: $hash")
        }
    }

    @Test
    fun aBadStringIsRefused() {
        val good = "LEHV6nWB2yk8pyo0adR*.7kCMdnj"
        val bad =
            mapOf(
                "empty" to "",
                "short" to "00000",
                "one letter less" to good.dropLast(1),
                "one more" to good + "0",
                "two more" to good + "00",
                "no letter of the 83" to good.replace('y', '"'),
                "not ASCII" to good.replace('y', 'é'),
                "a line end" to good.replace('y', '\n'),
                "an average over white" to "00" + "~~~~",
                "a wave over the last one" to good.dropLast(2) + "~~",
                "9 x 9 waves, as long as it says" to "~0" + "0".repeat(164),
            )
        for ((why, hash) in bad) assertNull(Blurhash.decode(hash, 8, 8), why)
    }

    @Test
    fun randomStringsNeverCrashIt() {
        val random = Random(83)
        val letters = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz#$%*+,-.:;=?@[]^_{|}~ é"
        var read = 0
        repeat(20_000) {
            val hash = CharArray(random.nextInt(0, 45)) { letters[random.nextInt(letters.length)] }.concatToString()
            if (Blurhash.decode(hash, 4, 4) != null) read++
        }
        assertTrue(read > 0, "the case: some are good")
    }
}
