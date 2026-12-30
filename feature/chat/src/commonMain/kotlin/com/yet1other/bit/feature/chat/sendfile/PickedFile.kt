package com.yet1other.bit.feature.chat.sendfile

/**
 * A file the user picked, still with the system and the app that has it: only the UI can reach it, and only for as long
 * as the app runs.
 */
fun interface PickedFile {
    /**
     * Writes it to the new file [path], at most [com.yet1other.bit.domain.file.FileLimits.MAX_BYTES]: it stops there,
     * because the size the other app gives may be wrong. Unless it is [FileCopy.Done], a part of it may be there then.
     * Off the main thread. Never throws because of the other app.
     */
    suspend fun copyTo(path: String): FileCopy
}
