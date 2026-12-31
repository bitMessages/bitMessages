package com.yet1other.bit.audio.wav

import kotlinx.io.Source
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readIntLe
import kotlinx.io.readShortLe
import kotlinx.io.readString

/**
 * How long the mono 16-bit PCM WAV file at [path] lasts, from its chunk headers alone; null for anything else ([Wav]'s
 * rules). Every file a note player gets is such a file, so no platform player or metadata reader has to open it for its
 * length.
 */
fun wavDurationMs(path: String, files: FileSystem = SystemFileSystem): Long? = runCatching {
    val file = Path(path)
    val size = files.metadataOrNull(file)?.size ?: return null
    files.source(file).buffered().use { durationMs(it, size) }
}
    .getOrNull()

/** Reads [source], a file of [size] bytes, up to the start of its samples. A file cut short throws. */
private fun durationMs(source: Source, size: Long): Long? {
    if (source.readString(TAG_BYTES) != "RIFF") return null
    source.skip(SIZE_BYTES)
    if (source.readString(TAG_BYTES) != "WAVE") return null
    var at = RIFF_BYTES
    var rate = 0L
    while (at + CHUNK_BYTES <= size) {
        val id = source.readString(TAG_BYTES)
        val length = source.readIntLe().toLong() and 0xFFFF_FFFFL
        at += CHUNK_BYTES
        if (id == "data") {
            if (rate <= 0) return null
            // A size past the end of the file, as a recorder killed before it fixed its header leaves.
            return minOf(length, size - at) / 2 * 1_000 / rate
        }
        // Chunks are padded to an even size.
        var left = length + (length and 1L)
        at += left
        if (id == "fmt ") {
            if (length < FMT_BYTES) return null
            val format = source.readShortLe().toInt()
            val channels = source.readShortLe().toInt()
            rate = source.readIntLe().toLong()
            source.skip(SIZE_BYTES + 2)
            val bits = source.readShortLe().toInt()
            if (format != 1 || channels != 1 || bits != 16) return null
            left -= FMT_BYTES
        }
        source.skip(left)
    }
    return null
}

private const val TAG_BYTES = 4L
private const val SIZE_BYTES = 4L
private const val RIFF_BYTES = 12L
private const val CHUNK_BYTES = 8L
private const val FMT_BYTES = 16L
