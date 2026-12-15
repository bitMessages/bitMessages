package com.yet1other.bit.wipe

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSFileManager
import platform.posix.ENOENT
import platform.posix.O_CREAT
import platform.posix.O_TRUNC
import platform.posix.O_WRONLY
import platform.posix.close
import platform.posix.errno
import platform.posix.fsync
import platform.posix.open
import platform.posix.unlink

actual fun fileWipeMarker(path: String): WipeMarker = FileWipeMarker(path)

@OptIn(ExperimentalForeignApi::class)
private class FileWipeMarker(private val path: String) : WipeMarker {

    override fun exists(): Boolean = NSFileManager.defaultManager.fileExistsAtPath(path)

    override fun write() {
        val parent = path.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) {
            check(NSFileManager.defaultManager.createDirectoryAtPath(parent, true, null, null)) { "wipe marker folder not created" }
        }
        val fd = open(path, O_WRONLY or O_CREAT or O_TRUNC, OWNER_READ_WRITE)
        check(fd >= 0) { "wipe marker not created (errno $errno)" }
        try {
            val byte = byteArrayOf(1)
            val written = byte.usePinned { platform.posix.write(fd, it.addressOf(0), 1u.convert()) }
            check(written.toLong() == 1L) { "wipe marker not written (errno $errno)" }
            check(fsync(fd) == 0) { "wipe marker not synced (errno $errno)" }
        } finally {
            close(fd)
        }
    }

    override fun delete() {
        if (unlink(path) != 0 && errno != ENOENT) error("wipe marker not deleted (errno $errno)")
    }

    private companion object {
        /** 0600: rw for the app only. A plain Int, since open() takes its mode as a C variadic argument. */
        const val OWNER_READ_WRITE: Int = 384
    }
}
