package com.yet1other.bit.audio.wav

/**
 * 16-bit signed little-endian PCM in a RIFF/WAVE file: the voice-note draft (VoiceFormat). Both phones' own players
 * play it, and joining two parts is copying their samples, so Record more needs no platform API.
 */
object Wav {
    const val HEADER_BYTES = 44

    /** A canonical 44-byte header for [dataBytes] of mono 16-bit PCM at [sampleRate]. */
    fun header(dataBytes: Int, sampleRate: Int): ByteArray {
        require(dataBytes >= 0 && dataBytes % 2 == 0) { "16-bit samples: an even number of bytes" }
        val out = ByteArray(HEADER_BYTES)
        out.ascii(0, "RIFF")
        out.int32(4, 36 + dataBytes)
        out.ascii(8, "WAVE")
        out.ascii(12, "fmt ")
        out.int32(16, 16)
        out.int16(20, FORMAT_PCM)
        out.int16(22, 1)
        out.int32(24, sampleRate)
        out.int32(28, sampleRate * 2)
        out.int16(32, 2)
        out.int16(34, 16)
        out.ascii(36, "data")
        out.int32(40, dataBytes)
        return out
    }

    /** A whole file: header and [samples]. */
    fun of(samples: ShortArray, sampleRate: Int): ByteArray {
        val out = header(samples.size * 2, sampleRate).copyOf(HEADER_BYTES + samples.size * 2)
        samples.forEachIndexed { i, sample -> out.int16(HEADER_BYTES + i * 2, sample.toInt()) }
        return out
    }

    /**
     * The samples of a mono 16-bit PCM file, or null for anything else. It walks the chunks, because a recorder may
     * write more than `fmt ` and `data` (AVAudioRecorder pads with `FLLR`). A `data` size larger than the file, as a
     * recorder killed before it fixed its header leaves, reads to the end of the file.
     */
    fun read(file: ByteArray): Pcm? {
        if (file.size < 12 || file.ascii(0) != "RIFF" || file.ascii(8) != "WAVE") return null
        var at = 12
        var rate = -1
        while (at + 8 <= file.size) {
            val id = file.ascii(at)
            val size = file.uint32(at + 4)
            val body = at + 8
            when (id) {
                "fmt " -> {
                    if (size < 16 || body + 16 > file.size) return null
                    val format = file.uint16(body)
                    val channels = file.uint16(body + 2)
                    val bits = file.uint16(body + 14)
                    if (format != FORMAT_PCM || channels != 1 || bits != 16) return null
                    rate = file.uint32(body + 4).toInt()
                }
                "data" -> {
                    if (rate <= 0) return null
                    val end = minOf(file.size.toLong(), body + size).toInt()
                    val count = (end - body) / 2
                    val samples = ShortArray(count) { i -> file.uint16(body + i * 2).toShort() }
                    return Pcm(samples, rate)
                }
            }
            // Chunks are padded to an even size.
            val next = body + size + (size and 1L)
            if (next > file.size) return null
            at = next.toInt()
        }
        return null
    }

    /** One file of [parts] in order, or null when one is not mono 16-bit PCM or the rates differ. */
    fun join(parts: List<ByteArray>): ByteArray? {
        if (parts.isEmpty()) return null
        val read = parts.map { read(it) ?: return null }
        val rate = read.first().sampleRate
        if (read.any { it.sampleRate != rate }) return null
        val all = ShortArray(read.sumOf { it.samples.size })
        var at = 0
        for (pcm in read) {
            pcm.samples.copyInto(all, at)
            at += pcm.samples.size
        }
        return of(all, rate)
    }

    private const val FORMAT_PCM = 1

    private fun ByteArray.ascii(at: Int, text: String) = text.forEachIndexed { i, c -> this[at + i] = c.code.toByte() }

    private fun ByteArray.ascii(at: Int): String =
        CharArray(4) { (this[at + it].toInt() and 0xFF).toChar() }.concatToString()

    private fun ByteArray.int16(at: Int, value: Int) {
        this[at] = value.toByte()
        this[at + 1] = (value shr 8).toByte()
    }

    private fun ByteArray.int32(at: Int, value: Int) {
        int16(at, value)
        int16(at + 2, value shr 16)
    }

    private fun ByteArray.uint16(at: Int): Int = (this[at].toInt() and 0xFF) or ((this[at + 1].toInt() and 0xFF) shl 8)

    private fun ByteArray.uint32(at: Int): Long = uint16(at).toLong() or (uint16(at + 2).toLong() shl 16)
}

/** Mono 16-bit samples at [sampleRate]. */
class Pcm(val samples: ShortArray, val sampleRate: Int) {
    val durationMs: Long
        get() = samples.size * 1_000L / sampleRate
}
