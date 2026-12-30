package com.yet1other.bit.media.file

import kotlinx.coroutines.flow.Flow

/**
 * An encrypted file on this phone. Its row in the database holds this: without the [key] what is on the flash cannot be
 * read.
 */
class StoredFile(val name: String, val key: ByteArray, val size: Long) {
    override fun toString(): String = "StoredFile($size B)"
}

/** What [FileStore.keep] took: [sha256] of the bytes as they were. */
class KeptFile(val file: StoredFile, val sha256: ByteArray)

/**
 * The files of the chats on disk (ADR-049 §4), encrypted, never whole in memory. The database decides which there are:
 * a file is written before its row and deleted after it, and [keepOnly] removes at the start what a crash left. After
 * [wipe] nothing is read or written any more: every call gives null or does nothing.
 */
interface FileStore {
    /**
     * Copies the file at [path] as it is. Null when it cannot be read, is empty, is over [maxBytes] or changes
     * meanwhile, or there is no room.
     */
    suspend fun keep(path: String, maxBytes: Long): KeptFile?

    /** A place for [size] bytes that are to come; nothing is written yet. */
    fun reserve(size: Long): StoredFile

    /** To go on writing [file] after what is whole of it. Null when it cannot be written now. */
    suspend fun write(file: StoredFile): FileWriter?

    /** [size] bytes from [at], fewer at the end. Null when that part is not here or was changed on the disk. */
    suspend fun read(file: StoredFile, at: Long, size: Int): ByteArray?

    /** Of all of [file]; null when it is not whole. */
    suspend fun sha256(file: StoredFile): ByteArray?

    /**
     * The path of a readable copy named [name], for another app or a viewer; [follow] removes it. Null when there is
     * none to give.
     */
    suspend fun copy(file: StoredFile, name: String): String?

    /**
     * Deletes the files with these [StoredFile.name]s and the readable copies this run made of them. The names of those
     * that are not on the disk any more; for the others the caller asks again.
     */
    suspend fun delete(names: Collection<String>): Set<String>

    /** Deletes every file but those with [names] and those made since the start, whose rows may be on their way. */
    suspend fun keepOnly(names: Set<String>)

    /**
     * Removes the readable copies now, and each time the app has not been [visible] for 10 minutes. Does not return.
     */
    suspend fun follow(visible: Flow<Boolean>)

    /**
     * For the emergency wipe: ends every use of this store and deletes all files and readable copies. Throws when
     * something is left.
     */
    suspend fun wipe()
}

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
