package com.yet1other.bit.wipe

import com.yet1other.bit.common.Log
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

actual fun fileWipeMarker(path: String): WipeMarker = FileWipeMarker(path)

private class FileWipeMarker(path: String) : WipeMarker {
    private val file = File(path)

    override fun exists(): Boolean = file.exists()

    override fun write(earlierLeft: Boolean) {
        val folder = file.parentFile
        if (folder != null && !folder.mkdirs() && !folder.isDirectory)
            throw IOException("wipe marker folder not created")
        RandomAccessFile(file, "rw").use { out ->
            out.write(if (earlierLeft) EARLIER_LEFT else THIS_WIPE)
            out.fd.sync()
        }
        syncFolder()
    }

    override fun earlierLeft(): Boolean? =
        try {
            file.inputStream().use { earlierLeft(it.read()) }
        } catch (_: IOException) {
            null
        }

    override fun delete() {
        if (file.exists() && !file.delete()) throw IOException("wipe marker not deleted")
        syncFolder()
    }

    private fun syncFolder() {
        val folder = file.parentFile ?: return
        try {
            FileChannel.open(folder.toPath(), StandardOpenOption.READ).use { it.force(true) }
        } catch (e: Exception) {
            // The type only: the message of a file exception holds the path.
            Log.w(TAG, "wipe marker folder not synced (${e::class.simpleName})")
        }
    }

    private companion object {
        const val TAG = "Wipe"
    }
}
