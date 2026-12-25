package com.yet1other.bit.media.file

/**
 * The platform's files, as [DefaultFileStore] needs them. Every call blocks. What is not there is not an error; anything else that fails throws.
 * [files] is a folder that no backup of the system takes, [copies] one in the app's cache.
 */
interface FileDisk {
    val files: String
    val copies: String

    /** Makes [folder] with its parents, out of every backup. */
    fun makeFolder(folder: String)

    /** The names inside [folder]; empty when there is no such folder. */
    fun list(folder: String): List<String>

    /** Deletes the file or the folder with all that is in it. Throws when it is still there. */
    fun delete(path: String)

    /** Null when it does not exist and is not to be made ([create]). */
    fun open(path: String, create: Boolean = false): DiskFile?

    /** What this app may still write, in bytes. */
    fun freeBytes(): Long
}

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

internal inline fun <T> DiskFile.use(block: (DiskFile) -> T): T = try {
    block(this)
} finally {
    close()
}
