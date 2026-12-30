package com.yet1other.bit.media.file

/** Files in memory, with the faults a real disk has. */
class MemoryDisk : FileDisk {
    val contents = mutableMapOf<String, ByteArray>()

    /** Bytes that can still be written. */
    var free = Long.MAX_VALUE

    /** The largest read or write so far. */
    var largest = 0

    /** The writes that still work. */
    var writesLeft = Int.MAX_VALUE

    override val files = "/files"
    override val copies = "/copies"

    override fun makeFolder(folder: String) = Unit

    override fun list(folder: String) =
        contents.keys.filter { it.startsWith("$folder/") }.map { it.removePrefix("$folder/") }

    override fun delete(path: String) {
        contents.keys.removeAll { it == path || it.startsWith("$path/") }
    }

    override fun open(path: String, create: Boolean): DiskFile? {
        if (path !in contents) if (create) contents[path] = ByteArray(0) else return null
        return object : DiskFile {
            override fun size() = contents.getValue(path).size.toLong()

            override fun read(at: Long, size: Int): ByteArray {
                largest = maxOf(largest, size)
                val all = contents.getValue(path)
                return all.copyOfRange(minOf(at.toInt(), all.size), minOf(at.toInt() + size, all.size))
            }

            override fun write(at: Long, data: ByteArray) {
                check(writesLeft-- > 0 && data.size <= free) { "full" }
                free -= data.size
                largest = maxOf(largest, data.size)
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
