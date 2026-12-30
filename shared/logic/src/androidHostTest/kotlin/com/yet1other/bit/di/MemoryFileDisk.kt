package com.yet1other.bit.di

import com.yet1other.bit.media.file.DiskFile
import com.yet1other.bit.media.file.FileDisk
import java.util.concurrent.ConcurrentHashMap

/** The disk of the chat files in memory: AndroidFileDisk needs a Context. [contents] by path. */
internal class MemoryFileDisk : FileDisk {
    val contents = ConcurrentHashMap<String, ByteArray>()

    /** Runs before each delete; what it throws is a file that cannot be deleted. */
    var onDelete: (path: String) -> Unit = {}

    override val files = "/files"
    override val copies = "/copies"

    override fun makeFolder(folder: String) = Unit

    override fun list(folder: String) =
        contents.keys.filter { it.startsWith("$folder/") }.map { it.removePrefix("$folder/") }

    override fun delete(path: String) {
        onDelete(path)
        contents.keys.removeAll { it == path || it.startsWith("$path/") }
    }

    override fun open(path: String, create: Boolean): DiskFile? {
        if (!contents.containsKey(path)) if (create) contents[path] = ByteArray(0) else return null
        return object : DiskFile {
            override fun size() = contents.getValue(path).size.toLong()

            override fun read(at: Long, size: Int): ByteArray {
                val all = contents.getValue(path)
                return all.copyOfRange(minOf(at.toInt(), all.size), minOf(at.toInt() + size, all.size))
            }

            override fun write(at: Long, data: ByteArray) {
                val all = contents.getValue(path)
                contents[path] =
                    all.copyOf(maxOf(all.size, at.toInt() + data.size)).also { data.copyInto(it, at.toInt()) }
            }

            override fun truncate(size: Long) {
                contents[path] = contents.getValue(path).copyOf(size.toInt())
            }

            override fun sync() = Unit

            override fun close() = Unit
        }
    }
}
