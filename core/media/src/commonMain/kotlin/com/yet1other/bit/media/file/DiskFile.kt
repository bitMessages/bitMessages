package com.yet1other.bit.media.file

/** An open file. Close it on every way out. */
interface DiskFile {
    fun size(): Long

    /** Up to [size] bytes from [at]; fewer only at the end of the file. */
    fun read(at: Long, size: Int): ByteArray

    fun write(at: Long, data: ByteArray)

    fun truncate(size: Long)

    /** On the flash when it returns. */
    fun sync()

    fun close()
}

internal inline fun <T> DiskFile.use(block: (DiskFile) -> T): T =
    try {
        block(this)
    } finally {
        close()
    }
