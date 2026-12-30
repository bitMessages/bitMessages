package com.yet1other.bit.media

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign

/** Pixels as 0xAARRGGBB, row by row. */
class Pixels(val width: Int, val height: Int, val argb: IntArray) {
    init {
        require(width > 0 && height > 0 && argb.size == width * height) { "$width x $height is not ${argb.size}" }
    }
}

/**
 * A picture as some 28 letters, shown blurred until its bytes are there (ADR-049 §2). The public blurhash format: the
 * picture is a sum of 4 x 3 or 3 x 4 cosine waves in linear light. One letter for the number of waves, one for the
 * largest amplitude, four for the average colour, two for each other wave, all in base 83.
 */
object Blurhash {
    /** What the wire takes (0x0C): 1 to 18 waves. */
    val LENGTHS = 6..40

    /** Of a small copy of the picture: the time grows with its pixels. Alpha is ignored. */
    fun encode(pixels: Pixels): String {
        val across = if (pixels.width >= pixels.height) 4 else 3
        val down = 7 - across
        val waves = Array(across * down) { wave(pixels, it % across, it / across) }
        val largest = waves.drop(1).maxOf { wave -> wave.maxOf { abs(it) } }
        val step = (largest * 166 - 0.5).toInt().coerceIn(0, 82)
        val scale = (step + 1) / 166.0
        return buildString {
            letters(across - 1 + (down - 1) * 9, 1)
            letters(step, 1)
            letters(waves[0].fold(0) { all, it -> (all shl 8) or toSrgb(it) }, 4)
            for (wave in waves.drop(1)) {
                letters(
                    wave.fold(0) { all, it ->
                        all * 19 + (signedPower(it / scale, 0.5) * 9 + 9.5).toInt().coerceIn(0, 18)
                    },
                    2,
                )
            }
        }
    }

    /** Null when [hash] is none: it comes from a stranger. */
    fun decode(hash: String, width: Int, height: Int): Pixels? {
        if (hash.length !in LENGTHS) return null
        val codes = IntArray(hash.length) { ALPHABET.indexOf(hash[it]) }
        if (codes.any { it < 0 }) return null
        fun number(from: Int, count: Int) = (from until from + count).fold(0) { all, i -> all * 83 + codes[i] }
        val across = codes[0] % 9 + 1
        val down = codes[0] / 9 + 1
        if (hash.length != 4 + 2 * across * down) return null
        val average = number(2, 4)
        if (average > 0xFFFFFF) return null
        val scale = (codes[1] + 1) / 166.0
        val waves =
            Array(across * down) { i ->
                if (i == 0) return@Array DoubleArray(3) { TO_LINEAR[average shr (16 - 8 * it) and 0xFF] }
                val value = number(4 + 2 * i, 2)
                if (value >= 19 * 19 * 19) return null
                DoubleArray(3) { signedPower((value / intArrayOf(361, 19, 1)[it] % 19 - 9) / 9.0, 2.0) * scale }
            }
        val x = cosines(across, width)
        val y = cosines(down, height)
        return Pixels(
            width,
            height,
            IntArray(width * height) { at ->
                var argb = 0xFF
                for (colour in 0..2) {
                    var light = 0.0
                    for (i in waves.indices) light +=
                        waves[i][colour] * x[i % across][at % width] * y[i / across][at / width]
                    argb = (argb shl 8) or toSrgb(light)
                }
                argb
            },
        )
    }

    /** How much of the wave of [across] and [down] half turns is in each colour. */
    private fun wave(pixels: Pixels, across: Int, down: Int): DoubleArray {
        val x = cosines(across + 1, pixels.width)[across]
        val y = cosines(down + 1, pixels.height)[down]
        val sum = DoubleArray(3)
        for (row in 0 until pixels.height) for (column in 0 until pixels.width) {
            val argb = pixels.argb[row * pixels.width + column]
            val part = x[column] * y[row]
            for (colour in 0..2) sum[colour] += part * TO_LINEAR[argb shr (16 - 8 * colour) and 0xFF]
        }
        val share = (if (across == 0 && down == 0) 1.0 else 2.0) / pixels.argb.size
        for (colour in 0..2) sum[colour] *= share
        return sum
    }

    /** At the middle of each pixel: there one colour has no wave but the average. */
    private fun cosines(waves: Int, size: Int) =
        Array(waves) { wave -> DoubleArray(size) { cos(PI * wave * (it + 0.5) / size) } }

    private fun signedPower(value: Double, power: Double) = abs(value).pow(power) * sign(value)

    private val TO_LINEAR =
        DoubleArray(256) {
            val value = it / 255.0
            if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }

    private fun toSrgb(linear: Double): Int {
        val value = linear.coerceIn(0.0, 1.0)
        return ((if (value <= 0.0031308) value * 12.92 else 1.055 * value.pow(1 / 2.4) - 0.055) * 255).roundToInt()
    }

    private fun StringBuilder.letters(value: Int, count: Int) {
        var divisor = 1
        repeat(count - 1) { divisor *= 83 }
        repeat(count) {
            append(ALPHABET[value / divisor % 83])
            divisor /= 83
        }
    }

    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz#$%*+,-.:;=?@[]^_{|}~"
}
