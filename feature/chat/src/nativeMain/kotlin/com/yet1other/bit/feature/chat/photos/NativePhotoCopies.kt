package com.yet1other.bit.feature.chat.photos

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager

/** [PhotoCopies] in [folder]. */
@OptIn(ExperimentalForeignApi::class)
internal class NativePhotoCopies(private val folder: String) : PhotoCopies {
    private val files = NSFileManager.defaultManager
    private var last = 0

    override fun newPath(): String {
        files.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
        return "$folder/${++last}"
    }

    override fun delete(path: String) {
        files.removeItemAtPath(path, error = null)
    }

    override fun clean() {
        files.contentsOfDirectoryAtPath(folder, error = null)?.forEach {
            files.removeItemAtPath("$folder/$it", error = null)
        }
    }
}
