package com.yet1other.bit.media.file

/**
 * An encrypted file on this phone. Its row in the database holds this: without the [key] what is on the flash cannot be
 * read.
 */
class StoredFile(val name: String, val key: ByteArray, val size: Long) {
    override fun toString(): String = "StoredFile($size B)"
}
