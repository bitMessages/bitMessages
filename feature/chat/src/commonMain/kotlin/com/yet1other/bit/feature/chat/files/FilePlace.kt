package com.yet1other.bit.feature.chat.files

/** Where the user wants a file of the chat to be saved, picked on the system's screen. */
fun interface FilePlace {
    /**
     * [copy] gives the path of a readable copy, or null when there is none. False when the file is not there whole: a part of it is deleted,
     * and what the user had at that place stays when nothing was written. Off the main thread.
     */
    suspend fun save(copy: suspend () -> String?): Boolean
}
