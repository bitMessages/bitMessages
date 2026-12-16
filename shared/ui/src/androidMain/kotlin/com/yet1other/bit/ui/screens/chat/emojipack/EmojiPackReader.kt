// A Kotlin port of EmojiPack.java from Telegram for Android (https://github.com/DrKLO/Telegram), which is licensed
// under the GNU GPL v2 or later; this file is part of BitMessage under the GNU GPL v3. The format is described in
// docs/licenses/emoji-pack.md. Changes from the original: Kotlin, reads from a ByteBuffer the caller opens, and
// throws IOException for a damaged file so the caller can fall back to the system font.
package com.yet1other.bit.ui.screens.chat.emojipack

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/**
 * Reads 64 by 64 emoji images from an EPK3 (version 2 or 3) emoji pack, the format of Telegram for Android's
 * `emoji.pack`. [emoji] returns a complete ARGB_8888 bitmap that the caller owns. Every call is synchronized.
 */
internal class EmojiPackReader(source: ByteBuffer) {
    private val buffer: ByteBuffer = source.duplicate().order(ByteOrder.LITTLE_ENDIAN)
    private val count: Int
    private val emojiCount: Int
    private val inflater = Inflater(true)
    private val options = BitmapFactory.Options()
    private var encoded = ByteArray(4096)
    private val decoded = ByteArray(PIXELS + 512)
    private val indices = ByteArray(PIXELS)
    private val pixels = IntArray(PIXELS)
    private val emojiPixels = IntArray(PIXELS)
    private val palette = IntArray(256)
    private val paletteBytes = ByteArray(1024)
    private val rootIds = IntArray(ROOT_CACHE_SIZE) { -1 }
    private val rootAges = LongArray(ROOT_CACHE_SIZE)
    private val rootMaps = arrayOfNulls<ByteArray>(ROOT_CACHE_SIZE)
    private var age = 0L

    init {
        val capacity = buffer.capacity()
        if (capacity < HEADER_SIZE || buffer.getInt(0) != MAGIC || (u16(4) != 2 && u16(4) != 3) ||
            u16(6) != ENTRY_SIZE || buffer.getInt(8) != SIDE || buffer.getInt(12) != SIDE ||
            buffer.getInt(24) != capacity || buffer.getInt(28) != 0
        ) {
            throw IOException("Unsupported or damaged EPK3 header")
        }
        count = buffer.getInt(16)
        emojiCount = buffer.getInt(20)
        if (count < 1 || count > 65535 || emojiCount < 0 || emojiCount > count ||
            HEADER_SIZE + count.toLong() * ENTRY_SIZE > capacity
        ) {
            throw IOException("Invalid EPK3 record count")
        }
        validateMetadata()
        options.inScaled = false
        options.inPreferredConfig = Bitmap.Config.ARGB_8888
        options.inPremultiplied = true
    }

    /** The image keyed `page * 4096 + index`, or null when the pack has none; throws IOException if it is damaged. */
    @Synchronized
    fun emoji(page: Int, index: Int): Bitmap? {
        val record = findEmoji(page, index)
        if (record < 0) return null
        return try {
            val maskId = u16(entry(record) + 2)
            if (maskId == NO_MASK) return decode(record)
            decodePixels(record, emojiPixels)
            decodePixels(find(maskId, emojiCount, count), pixels)
            for (i in 0 until PIXELS) {
                val color = emojiPixels[i]
                val alpha = ((color ushr 24) * (pixels[i] and 255) + 127) / 255
                emojiPixels[i] = (color and 0x00FFFFFF) or (alpha shl 24)
            }
            Bitmap.createBitmap(emojiPixels, SIDE, SIDE, Bitmap.Config.ARGB_8888)
        } catch (e: IllegalStateException) {
            throw IOException(e.message, e)
        } catch (e: IndexOutOfBoundsException) {
            throw IOException("Damaged emoji.pack: record out of bounds", e)
        }
    }

    private fun u16(offset: Int): Int = buffer.getShort(offset).toInt() and 0xFFFF

    private fun u8(offset: Int): Int = buffer.get(offset).toInt() and 0xFF

    private fun find(key: Int, first: Int, end: Int): Int {
        var low = first
        var high = end - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val value = u16(entry(mid))
            when {
                value < key -> low = mid + 1
                value > key -> high = mid - 1
                else -> return mid
            }
        }
        return -1
    }

    private fun findEmoji(x: Int, y: Int): Int {
        if (x !in 0..15 || y !in 0 until 4096) return -1
        return find(x * 4096 + y, 0, emojiCount)
    }

    private fun validateMetadata() {
        val dataStart = HEADER_SIZE + count * ENTRY_SIZE
        for (i in 0 until count) {
            val e = entry(i)
            if (i != 0 && i != emojiCount && u16(e) <= u16(e - ENTRY_SIZE)) throw IOException("Unsorted EPK3 IDs")
            val mask = u16(e + 2)
            if ((i >= emojiCount && mask != NO_MASK) ||
                (i < emojiCount && mask != NO_MASK && find(mask, emojiCount, count) < 0)
            ) {
                throw IOException("Invalid mask reference at record $i")
            }
            val offset = buffer.getInt(e + 4)
            val length = u16(e + 8)
            val a = u16(e + 10)
            val b = u16(e + 12)
            val colors = u16(e + 14)
            val codec = u8(e + 16)
            val prediction = u8(e + 17)
            val channels = u8(e + 18) and 127
            if (offset < dataStart || length == 0 || offset.toLong() + length > buffer.capacity() ||
                codec > MAP_REFERENCE || prediction > 6
            ) {
                throw IOException("Invalid EPK3 record $i")
            }
            if (codec == RGBA_WEBP || codec == FULL_IMAGE) {
                if (colors != 0 || u8(e + 18) != 0 || prediction != 0 || (u8(e + 19) and 127) != 0 ||
                    a != NO_MASK || b != NO_MASK
                ) {
                    throw IOException("Invalid full image record $i")
                }
                continue
            }
            val paletteLength = try {
                paletteLength(e)
            } catch (x: IllegalStateException) {
                throw IOException(x.message, x)
            }
            if (colors < 1 || colors > 256 || channels == 2 || channels > 4 ||
                (channels == 0 && colors != 256) ||
                (if (codec == MAP_REFERENCE) paletteLength != length else paletteLength >= length) ||
                (channels == 0 && ((u8(e + 19) and 1) != 0 || (u8(e + 18) and 128) != 0))
            ) {
                throw IOException("Invalid palette at record $i")
            }
            if ((codec == MAP_REFERENCE) != (prediction == 4)) throw IOException("Invalid map reference encoding")
            if (codec == MAP_REFERENCE && (a >= count || colors != u16(entry(a) + 14))) {
                throw IOException("Map reference palette size mismatch")
            }
            if (prediction == 0) {
                if (a != NO_MASK || b != NO_MASK) throw IOException("Unexpected root reference")
            } else {
                validateRoot(a, i)
                if (prediction == 3 || prediction == 5 || prediction == 6) {
                    validateRoot(b, i)
                } else if (b != NO_MASK) {
                    throw IOException("Unexpected second root")
                }
            }
        }
    }

    private fun validateRoot(root: Int, child: Int) {
        if (root >= count || root == child) throw IOException("Invalid root reference")
        val e = entry(root)
        if (u8(e + 16) > INDEX_WEBP || u8(e + 17) != 0 || u16(e + 10) != NO_MASK || u16(e + 12) != NO_MASK) {
            throw IOException("EPK3 dependency chains are forbidden")
        }
    }

    private fun decode(record: Int): Bitmap {
        val e = entry(record)
        val offset = buffer.getInt(e + 4)
        val length = u16(e + 8)
        val codec = u8(e + 16)
        if (codec == RGBA_WEBP || codec == FULL_IMAGE) {
            readBytes(offset, length)
            return if (codec == RGBA_WEBP) decodeWebp(20, length) else decodeBitmap(20, length)
        }
        decodePixels(record, pixels)
        return Bitmap.createBitmap(pixels, SIDE, SIDE, Bitmap.Config.ARGB_8888)
    }

    private fun decodePixels(record: Int, output: IntArray) {
        val e = entry(record)
        val offset = buffer.getInt(e + 4)
        val length = u16(e + 8)
        val codec = u8(e + 16)
        if (codec == RGBA_WEBP || codec == FULL_IMAGE) {
            readBytes(offset, length)
            options.inPremultiplied = false
            var bitmap: Bitmap? = null
            try {
                bitmap = if (codec == RGBA_WEBP) decodeWebp(20, length) else decodeBitmap(20, length)
                bitmap.getPixels(output, 0, SIDE, 0, 0, SIDE, SIDE)
            } finally {
                options.inPremultiplied = true
                bitmap?.recycle()
            }
            return
        }
        decodeIndices(record, indices)
        val colors = u16(e + 14)
        val channels = u8(e + 18) and 127
        val components = colors * channels
        val packed = (u8(e + 19) and 1) != 0
        val compressedPalette = (u8(e + 18) and 128) != 0
        if (compressedPalette) {
            val compressedLength = paletteLength(e) - 2
            readBytes(offset + 2, compressedLength)
            inflate(compressedLength, if (packed) (components * 7 + 7) / 8 else components)
        }
        if (packed) {
            for (i in 0 until components) {
                val bit = i * 7
                val shift = bit and 7
                val pos = bit ushr 3
                var v = (if (compressedPalette) decoded[pos].toInt() and 255 else u8(offset + pos)) ushr shift
                if (shift > 1) {
                    v = v or ((if (compressedPalette) decoded[pos + 1].toInt() and 255 else u8(offset + pos + 1)) shl (8 - shift))
                }
                v = v and 127
                paletteBytes[i] = ((v shl 1) or (v ushr 6)).toByte()
            }
        } else if (compressedPalette) {
            System.arraycopy(decoded, 0, paletteBytes, 0, components)
        } else {
            for (i in 0 until components) paletteBytes[i] = buffer.get(offset + i)
        }
        var cursor = 0
        for (i in 0 until colors) {
            palette[i] = when (channels) {
                0 -> -0x1000000 or i * 0x010101
                1 -> -0x1000000 or (paletteBytes[cursor++].toInt() and 255) * 0x010101
                else -> {
                    val r = paletteBytes[cursor++].toInt() and 255
                    val g = paletteBytes[cursor++].toInt() and 255
                    val b = paletteBytes[cursor++].toInt() and 255
                    val a = if (channels == 4) paletteBytes[cursor++].toInt() and 255 else 255
                    (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
        for (i in 0 until PIXELS) {
            val index = indices[i].toInt() and 255
            if (index >= colors) throw damaged("Palette index out of range")
            output[i] = palette[index]
        }
    }

    private fun rootMap(record: Int): ByteArray {
        var slot = 0
        for (i in 0 until ROOT_CACHE_SIZE) {
            if (rootIds[i] == record) {
                rootAges[i] = ++age
                return rootMaps[i]!!
            }
            if (rootAges[i] < rootAges[slot]) slot = i
        }
        val map = rootMaps[slot] ?: ByteArray(PIXELS).also { rootMaps[slot] = it }
        // Mark invalid first: a failed decode must not leave a partially overwritten cache hit.
        rootIds[slot] = -1
        decodeIndices(record, map)
        rootIds[slot] = record
        rootAges[slot] = ++age
        return map
    }

    private fun decodeIndices(record: Int, result: ByteArray) {
        val e = entry(record)
        val prediction = u8(e + 17)
        var a: ByteArray? = null
        var b: ByteArray? = null
        var aColors = 0
        var bColors = 0
        if (prediction != 0) {
            val aId = u16(e + 10)
            a = rootMap(aId)
            aColors = u16(entry(aId) + 14)
            if (prediction == 3 || prediction == 5 || prediction == 6) {
                val bId = u16(e + 12)
                b = rootMap(bId)
                bColors = u16(entry(bId) + 14)
            }
        }
        val aTransform = (u8(e + 19) ushr 1) and 7
        val bTransform = (u8(e + 19) ushr 4) and 7
        if (prediction == 4) {
            for (i in 0 until PIXELS) result[i] = a!![sourceIndex(i, aTransform)]
            return
        }
        val lutLength = aColors + bColors
        val paletteLength = paletteLength(e)
        var offset = buffer.getInt(e + 4) + paletteLength
        var length = u16(e + 8) - paletteLength
        var cut = 32
        if (prediction == 5 || prediction == 6) {
            if (length < 2) throw damaged("Truncated split record")
            cut = u8(offset++)
            length--
            if (cut < 1 || cut >= SIDE) throw damaged("Invalid split position")
        }
        readBytes(offset, length)
        if (u8(e + 16) == DEFLATE) {
            inflate(length, PIXELS + lutLength)
            System.arraycopy(decoded, lutLength, result, 0, PIXELS)
        } else {
            if (length <= lutLength) throw damaged("Truncated index WebP")
            System.arraycopy(encoded, 20, decoded, 0, lutLength)
            val bitmap = decodeWebp(20 + lutLength, length - lutLength)
            try {
                bitmap.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
                for (i in 0 until PIXELS) result[i] = pixels[i].toByte()
            } finally {
                bitmap.recycle()
            }
        }
        val lut = decoded
        if (prediction == 1 || prediction == 2) {
            for (i in 0 until PIXELS) {
                val index = a!![sourceIndex(i, aTransform)].toInt() and 255
                if (index >= aColors) throw damaged("Root index out of range")
                val p = lut[index].toInt() and 255
                val residual = result[i].toInt() and 255
                result[i] = (if (prediction == 1) residual xor p else residual + p).toByte()
            }
        } else if (prediction == 3 || prediction == 5 || prediction == 6) {
            for (i in 0 until PIXELS) {
                val left = if (prediction == 6) (i ushr 6) < cut else (i and 63) < cut
                val index = (if (left) a!![sourceIndex(i, aTransform)] else b!![sourceIndex(i, bTransform)]).toInt() and 255
                if (index >= (if (left) aColors else bColors)) throw damaged("Half root index out of range")
                val p = lut[(if (left) 0 else aColors) + index].toInt() and 255
                result[i] = ((result[i].toInt() and 255) + p).toByte()
            }
        }
        val colors = u16(e + 14)
        if (colors < 256) {
            for (value in result) if ((value.toInt() and 255) >= colors) throw damaged("Decoded index out of range")
        }
    }

    private fun readBytes(offset: Int, length: Int) {
        if (encoded.size < length + 21) {
            var size = encoded.size
            while (size < length + 21) size = size shl 1
            encoded = ByteArray(size)
        }
        // Only this small record is copied; the pack itself is never read in full.
        val view = buffer.duplicate()
        view.position(offset)
        view.get(encoded, 20, length)
    }

    private fun paletteLength(e: Int): Int {
        if ((u8(e + 18) and 128) != 0) {
            if (u16(e + 8) < 3) throw damaged("Truncated compressed palette")
            val length = u16(buffer.getInt(e + 4))
            if (length == 0 || length + 2 > u16(e + 8)) throw damaged("Invalid compressed palette")
            return length + 2
        }
        val n = u16(e + 14) * (u8(e + 18) and 127)
        return if ((u8(e + 19) and 1) != 0) (n * 7 + 7) / 8 else n
    }

    private fun putInt(offset: Int, value: Int) {
        encoded[offset] = value.toByte()
        encoded[offset + 1] = (value ushr 8).toByte()
        encoded[offset + 2] = (value ushr 16).toByte()
        encoded[offset + 3] = (value ushr 24).toByte()
    }

    private fun decodeWebp(offset: Int, length: Int): Bitmap {
        // Restore the standard 20-byte RIFF/VP8L wrapper that the pack leaves out.
        val start = offset - 20
        val pad = length and 1
        putInt(start, 0x46464952) // RIFF
        putInt(start + 4, 12 + length + pad)
        putInt(start + 8, 0x50424557) // WEBP
        putInt(start + 12, 0x4C385056) // VP8L
        putInt(start + 16, length)
        if (pad != 0) encoded[offset + length] = 0
        return decodeBitmap(start, 20 + length + pad)
    }

    private fun decodeBitmap(offset: Int, length: Int): Bitmap {
        val bitmap = BitmapFactory.decodeByteArray(encoded, offset, length, options)
            ?: throw damaged("Bitmap decoder rejected image")
        if (bitmap.width != SIDE || bitmap.height != SIDE) {
            bitmap.recycle()
            throw damaged("Unexpected bitmap dimensions")
        }
        return bitmap
    }

    private fun inflate(length: Int, expected: Int) {
        inflater.reset()
        inflater.setInput(encoded, 20, length)
        try {
            var total = 0
            while (total < expected) {
                val n = inflater.inflate(decoded, total, expected - total)
                if (n == 0) throw damaged("Truncated DEFLATE stream")
                total += n
            }
            // Consume a possible final end marker without accepting extra output.
            if (!inflater.finished()) {
                val n = inflater.inflate(indices, 0, 1)
                if (n != 0 || !inflater.finished()) throw damaged("Oversized DEFLATE stream")
            }
            if (inflater.remaining != 0) throw damaged("Trailing DEFLATE bytes")
        } catch (e: DataFormatException) {
            throw IllegalStateException("Damaged EPK3 DEFLATE stream", e)
        }
    }

    private companion object {
        const val MAGIC = 0x334B5045 // "EPK3"
        const val NO_MASK = 0xFFFF
        const val HEADER_SIZE = 32
        const val ENTRY_SIZE = 20
        const val SIDE = 64
        const val PIXELS = SIDE * SIDE
        const val ROOT_CACHE_SIZE = 8

        const val DEFLATE = 0
        const val INDEX_WEBP = 1
        const val RGBA_WEBP = 2
        const val FULL_IMAGE = 3
        const val MAP_REFERENCE = 4

        fun entry(record: Int): Int = HEADER_SIZE + record * ENTRY_SIZE

        fun sourceIndex(i: Int, transform: Int): Int {
            var x = i and 63
            var y = i ushr 6
            if ((transform and 1) != 0) x = 63 - x
            if ((transform and 2) != 0) y = 63 - y
            return if ((transform and 4) != 0) (x shl 6) or y else (y shl 6) or x
        }

        fun damaged(message: String) = IllegalStateException("Damaged emoji.pack: $message")
    }
}
