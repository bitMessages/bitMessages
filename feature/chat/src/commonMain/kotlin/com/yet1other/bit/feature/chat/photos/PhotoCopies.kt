package com.yet1other.bit.feature.chat.photos

/**
 * The picked pictures on their way through the encoder, and the picked file while its page is open: files in one folder
 * of the app's cache, so an emergency wipe takes them with the cache. A copy lives until it is encoded or stored; one
 * that is there when the app starts was left by a crash or a kill. Only a photo of the camera may still be waited for
 * then: the system can end the app while the camera is open, and gives it the photo after its next start.
 */
interface PhotoCopies {
    /** A new path in the folder; the file does not exist yet. */
    fun newPath(): String

    fun delete(path: String)

    /** Deletes every copy but a recent photo of the camera. Once per start, before anything can be picked. */
    fun clean()

    /** Deletes the camera's photos that [clean] left and nobody came for. */
    fun cleanTaken() = Unit

    companion object {
        /** The folder's name in the cache. */
        const val FOLDER = "picked-photos"

        /** Inside [FOLDER]: where Android's camera app writes. */
        const val CAMERA = "camera"
    }
}
