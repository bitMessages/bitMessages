package com.yet1other.bit.feature.chat.photos

import java.io.File

/** [PhotoCopies] in [folder]. */
internal class AndroidPhotoCopies(private val folder: File) : PhotoCopies {
    private var last = 0

    override fun newPath(): String {
        folder.mkdirs()
        return File(folder, "${++last}").path
    }

    override fun delete(path: String) {
        File(path).delete()
    }

    override fun clean() {
        folder.listFiles()?.forEach { it.deleteRecursively() }
    }
}
