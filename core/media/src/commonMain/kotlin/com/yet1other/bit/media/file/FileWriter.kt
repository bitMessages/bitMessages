package com.yet1other.bit.media.file

/** Writes one file from start to end. Not for use by two at once. */
interface FileWriter {
    /**
     * Bytes that a new [FileStore.write] would find: the last ones appended are not yet among them, until the file is
     * whole.
     */
    val kept: Long

    /** False when it did not go on the disk, or there is more than the file has. Nothing more is taken then. */
    suspend fun append(data: ByteArray): Boolean
}
