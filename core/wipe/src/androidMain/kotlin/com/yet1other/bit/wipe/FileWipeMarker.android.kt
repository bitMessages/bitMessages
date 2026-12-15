package com.yet1other.bit.wipe

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

actual fun fileWipeMarker(path: String): WipeMarker = FileWipeMarker(path)

private class FileWipeMarker(path: String) : WipeMarker {
    private val file = File(path)

    override fun exists(): Boolean = file.exists()

    override fun write() {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { out ->
            out.write(1)
            out.flush()
            out.fd.sync()
        }
    }

    override fun delete() {
        if (file.exists() && !file.delete()) throw IOException("wipe marker not deleted")
    }
}
