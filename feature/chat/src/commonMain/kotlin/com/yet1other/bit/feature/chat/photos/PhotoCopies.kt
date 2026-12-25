package com.yet1other.bit.feature.chat.photos

/**
 * The picked pictures on their way through the encoder: files in one folder of the app's cache, so an emergency wipe takes them with
 * the cache. A copy lives until it is encoded; one that is there when the app starts was left by a crash or a kill.
 */
interface PhotoCopies {
    /** A new path in the folder; the file does not exist yet. */
    fun newPath(): String

    fun delete(path: String)

    /** Deletes every copy. Once per start, before anything can be picked. */
    fun clean()

    companion object {
        /** The folder's name in the cache. */
        const val FOLDER = "picked-photos"
    }
}
