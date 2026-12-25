package com.yet1other.bit.media.file

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** `files` in noBackupFilesDir, so in no backup to the cloud or to another phone, and the copies in the cache. */
class AndroidFileDisk internal constructor(private val base: File, cache: File) : FileDisk {
    constructor(context: Context) : this(context.noBackupFilesDir, context.cacheDir)

    override val files: String = File(base, "files").path
    override val copies: String = File(cache, "open-files").path

    override fun makeFolder(folder: String) {
        if (!File(folder).mkdirs() && !File(folder).isDirectory) throw IOException("folder not made")
    }

    override fun list(folder: String): List<String> = File(folder).list()?.toList().orEmpty()

    override fun delete(path: String) {
        val file = File(path)
        file.deleteRecursively()
        if (file.exists()) throw IOException("not deleted")
    }

    override fun open(path: String, create: Boolean): DiskFile? {
        val file = File(path)
        if (!create && !file.isFile) return null
        // The file to send need not be writable; ours are.
        return JvmDiskFile(RandomAccessFile(file, if (create || file.canWrite()) "rw" else "r"))
    }

    override fun freeBytes(): Long = base.usableSpace
}

private class JvmDiskFile(private val file: RandomAccessFile) : DiskFile {
    override fun size(): Long = file.length()

    override fun read(at: Long, size: Int): ByteArray {
        val out = ByteArray(size)
        file.seek(at)
        var done = 0
        while (done < size) {
            val n = file.read(out, done, size - done)
            if (n < 0) break
            done += n
        }
        return if (done == size) out else out.copyOf(done)
    }

    override fun write(at: Long, data: ByteArray) {
        file.seek(at)
        file.write(data)
    }

    override fun truncate(size: Long) = file.setLength(size)

    override fun sync() = file.fd.sync()

    override fun close() = file.close()
}
