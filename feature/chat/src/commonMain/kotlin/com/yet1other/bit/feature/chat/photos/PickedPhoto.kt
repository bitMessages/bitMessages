package com.yet1other.bit.feature.chat.photos

/** A picture the user picked, still with the system: only the UI can reach it, and only for as long as the app runs. */
fun interface PickedPhoto {
    /**
     * Writes it to the new file [path]. False when it cannot be read, and a part of it may be there then. Off the main
     * thread.
     */
    suspend fun copyTo(path: String): Boolean

    /** Nobody takes it any more: what this app has of it goes. Harmless after [copyTo], and twice. */
    fun discard() = Unit
}
