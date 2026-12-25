package com.yet1other.bit.media.file

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.posix.ENOENT
import platform.posix.O_CREAT
import platform.posix.O_RDONLY
import platform.posix.O_RDWR
import platform.posix.SEEK_END
import platform.posix.errno
import platform.posix.fsync
import platform.posix.ftruncate
import platform.posix.lseek
import platform.posix.pread
import platform.posix.pwrite

/** `files` in Application Support, out of the backups to iCloud and a computer, and the copies in the caches, which are in none. */
@OptIn(ExperimentalForeignApi::class)
class NativeFileDisk internal constructor(private val support: String, caches: String) : FileDisk {
    constructor() : this(directory(NSApplicationSupportDirectory), directory(NSCachesDirectory))

    private val manager = NSFileManager.defaultManager

    override val files: String = "$support/files"
    override val copies: String = "$caches/open-files"

    override fun makeFolder(folder: String) {
        if (manager.fileExistsAtPath(folder)) return
        check(manager.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)) { "folder not made" }
        val excluded = NSURL.fileURLWithPath(folder, isDirectory = true)
            .setResourceValue(NSNumber(bool = true), forKey = NSURLIsExcludedFromBackupKey, error = null)
        check(excluded) { "folder not taken out of the backup" }
    }

    override fun list(folder: String): List<String> = manager.contentsOfDirectoryAtPath(folder, error = null)?.map { it.toString() }.orEmpty()

    override fun delete(path: String) {
        manager.removeItemAtPath(path, error = null)
        check(!manager.fileExistsAtPath(path)) { "not deleted" }
    }

    override fun open(path: String, create: Boolean): DiskFile? {
        val fd = when {
            create -> platform.posix.open(path, O_RDWR or O_CREAT, OWNER_READ_WRITE)
            // The file to send need not be writable; ours are.
            else -> platform.posix.open(path, O_RDWR).takeIf { it >= 0 || errno == ENOENT } ?: platform.posix.open(path, O_RDONLY)
        }
        if (fd < 0) {
            check(!create && errno == ENOENT) { "not opened (errno $errno)" }
            return null
        }
        return PosixDiskFile(fd)
    }

    override fun freeBytes(): Long {
        val free = manager.attributesOfFileSystemForPath(support, error = null)?.get(NSFileSystemFreeSize) as? NSNumber
        return checkNotNull(free) { "free space not known" }.longLongValue
    }

    private companion object {
        /** 0600. A plain Int, since open() takes its mode as a C variadic argument. */
        const val OWNER_READ_WRITE: Int = 384

        fun directory(kind: ULong): String = NSSearchPathForDirectoriesInDomains(kind, NSUserDomainMask, true).first() as String
    }
}

@OptIn(ExperimentalForeignApi::class)
private class PosixDiskFile(private val fd: Int) : DiskFile {
    override fun size(): Long = lseek(fd, 0, SEEK_END).also { check(it >= 0) { "no size (errno $errno)" } }

    override fun read(at: Long, size: Int): ByteArray {
        if (size == 0) return ByteArray(0)
        val out = ByteArray(size)
        var done = 0
        out.usePinned { pinned ->
            while (done < size) {
                val n = pread(fd, pinned.addressOf(done), (size - done).convert(), at + done).toInt()
                check(n >= 0) { "not read (errno $errno)" }
                if (n == 0) break
                done += n
            }
        }
        return if (done == size) out else out.copyOf(done)
    }

    override fun write(at: Long, data: ByteArray) {
        if (data.isEmpty()) return
        var done = 0
        data.usePinned { pinned ->
            while (done < data.size) {
                val n = pwrite(fd, pinned.addressOf(done), (data.size - done).convert(), at + done).toInt()
                check(n > 0) { "not written (errno $errno)" }
                done += n
            }
        }
    }

    override fun truncate(size: Long) = check(ftruncate(fd, size) == 0) { "not cut (errno $errno)" }

    override fun sync() = check(fsync(fd) == 0) { "not synced (errno $errno)" }

    override fun close() {
        platform.posix.close(fd)
    }
}
