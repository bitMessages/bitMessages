package com.yet1other.bit.feature.chat.viewer

/**
 * A photo on its way out of the app: into the phone's photo library, or to another app. Only the JPEG goes, which holds
 * nothing but the picture. [copy] makes files in one folder of the app's cache, so an emergency wipe takes them with
 * the cache.
 */
interface PhotoExport {
    suspend fun save(jpeg: ByteArray): SaveResult

    /** The path of a file to share; the ones shared before are deleted. Null when it could not be written. */
    suspend fun copy(jpeg: ByteArray): String?

    fun delete(path: String)

    /** Deletes every copy. Once per start, before anything can be shared. */
    fun clean()

    companion object {
        /** The folder's name in the cache; Android's file provider names it too. */
        const val FOLDER = "shared-photos"
    }
}

enum class SaveResult {
    Saved,

    /** The user did not let the app add photos to the library. */
    NotAllowed,
    Failed,
}
