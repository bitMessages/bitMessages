package com.yet1other.bit.wipe

import com.yet1other.bit.common.Log
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSFileManager
import platform.posix.ENOENT
import platform.posix.F_FULLFSYNC
import platform.posix.O_CREAT
import platform.posix.O_RDONLY
import platform.posix.O_WRONLY
import platform.posix.close
import platform.posix.errno
import platform.posix.fcntl
import platform.posix.fsync
import platform.posix.open
import platform.posix.unlink

actual fun fileWipeMarker(path: String): WipeMarker = FileWipeMarker(path)

@OptIn(ExperimentalForeignApi::class)
private class FileWipeMarker(private val path: String) : WipeMarker {

    override fun exists(): Boolean = NSFileManager.defaultManager.fileExistsAtPath(path)

    private val parent = path.substringBeforeLast('/', "")

    override fun write(earlierLeft: Boolean) {
        if (parent.isNotEmpty()) {
            check(NSFileManager.defaultManager.createDirectoryAtPath(parent, true, null, null)) {
                "wipe marker folder not created"
            }
        }
        val fd = open(path, O_WRONLY or O_CREAT, OWNER_READ_WRITE)
        check(fd >= 0) { "wipe marker not created (errno $errno)" }
        try {
            val byte = byteArrayOf((if (earlierLeft) EARLIER_LEFT else THIS_WIPE).toByte())
            val written = byte.usePinned { platform.posix.write(fd, it.addressOf(0), 1u.convert()) }
            check(written.toLong() == 1L) { "wipe marker not written (errno $errno)" }
            check(syncToDisk(fd)) { "wipe marker not synced (errno $errno)" }
        } finally {
            close(fd)
        }
        syncFolder()
    }

    override fun earlierLeft(): Boolean? {
        val fd = open(path, O_RDONLY)
        if (fd < 0) return null
        try {
            val byte = ByteArray(1)
            val read = byte.usePinned { platform.posix.read(fd, it.addressOf(0), 1u.convert()) }
            return if (read.toLong() == 1L) earlierLeft(byte[0].toInt()) else null
        } finally {
            close(fd)
        }
    }

    override fun delete() {
        if (unlink(path) != 0 && errno != ENOENT) error("wipe marker not deleted (errno $errno)")
        syncFolder()
    }

    /**
     * fsync alone leaves the data in the drive's cache on Apple systems; F_FULLFSYNC empties it. Not every file system
     * knows it, so fsync decides then, as it did before.
     */
    private fun syncToDisk(fd: Int): Boolean = fcntl(fd, F_FULLFSYNC) != -1 || fsync(fd) == 0

    private fun syncFolder() {
        if (parent.isEmpty()) return
        val fd = open(parent, O_RDONLY)
        val synced = fd >= 0 && syncToDisk(fd)
        val failure = errno
        if (fd >= 0) close(fd)
        if (!synced) Log.w(TAG, "wipe marker folder not synced (errno $failure)")
    }

    private companion object {
        const val TAG = "Wipe"

        /** 0600: rw for the app only. A plain Int, since open() takes its mode as a C variadic argument. */
        const val OWNER_READ_WRITE: Int = 384
    }
}
