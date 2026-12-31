package com.yet1other.bit.media.file

/**
 * The platform's files, as [DefaultFileStore] needs them. Every call blocks. What is not there is not an error;
 * anything else that fails throws. [files] is a folder that no backup of the system takes, [copies] one in the app's
 * cache.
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
}
