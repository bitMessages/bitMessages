package com.yet1other.bit.media.file

import com.yet1other.bit.common.Log
import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.crypto.ChaChaPoly
import com.yet1other.bit.crypto.Sha256Stream
import com.yet1other.bit.domain.file.FileName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * [FileStore] over a [FileDisk]. A stored file is a row of blocks of [BLOCK] bytes (the last one shorter), each sealed
 * with ChaCha20-Poly1305: the key of the file, 4 random bytes and the index of the block as the nonce, the size of the
 * whole file as associated data. The random bytes stand before the block. So a block that was changed, moved or taken
 * from another file does not open, and the size that the row knows tells a file that was cut.
 *
 * The random bytes are for a block that is written once more because the first time failed or was torn: a nonce is
 * never used twice, and the ciphers of Java refuse to.
 */
class DefaultFileStore(
    private val disk: FileDisk,
    private val random: RandomBytes,
    private val wall: WallClock,
    private val dispatcher: CoroutineDispatcher,
) : FileStore {
    /** One use of the disk at a time, and none while or after [wipe]. */
    private val lock = Mutex()

    /** Under [lock]. */
    private var wiped = false

    /** Under [lock]: names of this run, which [keepOnly] leaves alone. */
    private val made = mutableSetOf<String>()

    /**
     * Under [lock]: the folders of the readable copies that are there, by the name of the stored file. Those of an
     * earlier run go at the start ([follow]).
     */
    private val copies = mutableMapOf<String, List<String>>()

    override suspend fun keep(path: String, maxBytes: Long): KeptFile? =
        onDisk("keep a file") {
            val source = disk.open(path) ?: return@onDisk null
            source.use {
                val size = source.size()
                if (size !in 1..maxBytes) return@onDisk null
                val file = reserve(size)
                val sha256 =
                    try {
                        write(file, source)
                    } catch (e: Exception) {
                        runCatching { disk.delete(pathOf(file.name)) }
                        throw e
                    }
                KeptFile(file, sha256)
            }
        }

    private fun write(file: StoredFile, source: DiskFile): ByteArray {
        val hash = Sha256Stream()
        openToWrite(file).use { target ->
            for (index in 0 until blocksOf(file.size)) {
                val data = source.read(index * BLOCK, BLOCK)
                check(data.size == sizeOfBlock(file.size, index)) { "the file became shorter" }
                hash.update(data)
                target.write(index * SEALED, seal(file, index, data))
            }
            check(source.read(file.size, 1).isEmpty()) { "the file became longer" }
            target.sync()
        }
        return hash.digest()
    }

    override fun reserve(size: Long): StoredFile {
        require(size > 0) { "an empty file is not kept" }
        return StoredFile(random.next(NAME_BYTES).toHex(), random.next(KEY_BYTES), size)
    }

    override suspend fun write(file: StoredFile): FileWriter? =
        onDisk("open a file to write") {
            openToWrite(file).use { target ->
                // The last block may be torn: what does not open is written again.
                var whole = 0L
                while (whole < blocksOf(file.size) && block(file, target, whole) != null) whole++
                target.truncate(minOf(whole * SEALED, sealedSize(file.size)))
                Writer(file, whole)
            }
        }

    private inner class Writer(private val file: StoredFile, private var blocks: Long) : FileWriter {
        private var waiting = ByteArray(0)
        private var failed = false

        override val kept: Long
            get() = minOf(blocks * BLOCK, file.size)

        override suspend fun append(data: ByteArray): Boolean {
            if (failed || data.size > file.size - kept - waiting.size) return false.also { failed = true }
            waiting += data
            while (waiting.isNotEmpty() && waiting.size >= sizeOfBlock(file.size, blocks)) {
                val size = sizeOfBlock(file.size, blocks)
                val block = waiting.copyOf(size)
                val done =
                    onDisk("write a file") {
                        // Not made here: a file deleted meanwhile does not come back.
                        disk.open(pathOf(file.name))?.use { target ->
                            target.write(blocks * SEALED, seal(file, blocks, block))
                            if (blocks + 1 == blocksOf(file.size)) target.sync()
                        }
                    }
                if (done == null) return false.also { failed = true }
                waiting = waiting.copyOfRange(size, waiting.size)
                blocks++
            }
            return true
        }
    }

    override suspend fun read(file: StoredFile, at: Long, size: Int): ByteArray? {
        if (at !in 0 until file.size || size <= 0) return null
        val end = minOf(at + size, file.size)
        return onDisk("read a file") {
            disk.open(pathOf(file.name))?.use { source ->
                val out = ByteArray((end - at).toInt())
                for (index in at / BLOCK..(end - 1) / BLOCK) {
                    val data = block(file, source, index) ?: return@onDisk null
                    val start = index * BLOCK
                    val from = maxOf(at, start)
                    data.copyInto(
                        out,
                        (from - at).toInt(),
                        (from - start).toInt(),
                        (minOf(end, start + data.size) - start).toInt(),
                    )
                }
                out
            }
        }
    }

    override suspend fun sha256(file: StoredFile): ByteArray? =
        onDisk("check a file") {
            val hash = Sha256Stream()
            if (readAll(file, hash::update)) hash.digest() else null
        }

    override suspend fun copy(file: StoredFile, name: String): String? =
        onDisk("copy a file") {
            val clean = FileName.clean(name) ?: return@onDisk null
            // A folder for each copy: two files may have one name.
            val folder = "${disk.copies}/${random.next(NAME_BYTES).toHex()}"
            disk.makeFolder(folder)
            val path = "$folder/$clean"
            var whole = false
            try {
                disk.open(path, create = true)?.use { target ->
                    var at = 0L
                    whole =
                        readAll(file) {
                            target.write(at, it)
                            at += it.size
                        }
                }
            } finally {
                if (!whole) runCatching { disk.delete(folder) }
            }
            if (whole) copies[file.name] = copies[file.name].orEmpty() + folder
            path.takeIf { whole }
        }

    /** False when it is not whole: [take] may have got a part of it then. */
    private fun readAll(file: StoredFile, take: (ByteArray) -> Unit): Boolean =
        disk.open(pathOf(file.name))?.use { source ->
            source.size() == sealedSize(file.size) &&
                (0 until blocksOf(file.size)).all { index -> block(file, source, index)?.also(take) != null }
        } ?: false

    override suspend fun delete(names: Collection<String>): Set<String> {
        if (names.isEmpty()) return emptySet()
        return onDisk("delete files") {
                val gone = deleteEach(names)
                // One that stays goes with all the others soon.
                for (folder in names.flatMap { copies.remove(it).orEmpty() }) runCatching { disk.delete(folder) }
                gone
            }
            .orEmpty()
    }

    override suspend fun keepOnly(names: Set<String>) {
        onDisk("delete files without a row") {
            deleteEach(disk.list(disk.files).filter { it !in names && it !in made })
        }
    }

    /** Those that are gone now. */
    private fun deleteEach(names: Collection<String>): Set<String> {
        val gone =
            names.filterTo(mutableSetOf()) { name ->
                name.all { it in NAME_CHARS } && runCatching { disk.delete(pathOf(name)) }.isSuccess
            }
        if (gone.size < names.size) Log.w(TAG, "${names.size - gone.size} files not deleted")
        return gone
    }

    override suspend fun follow(visible: Flow<Boolean>) {
        clearCopies()
        var leftAt: Long? = null
        visible.distinctUntilChanged().collectLatest { shown ->
            if (shown) {
                // A delay stands still while the phone sleeps.
                if (leftAt?.let { wall.nowEpochMs() - it >= COPIES_MS } == true) clearCopies()
                leftAt = null
            } else {
                leftAt = wall.nowEpochMs()
                delay(COPIES_MS)
                clearCopies()
            }
        }
    }

    private suspend fun clearCopies() {
        onDisk("delete the readable copies") {
            disk.delete(disk.copies)
            copies.clear()
        }
    }

    override suspend fun wipe() =
        withContext(dispatcher) {
            lock.withLock {
                wiped = true
                // Both, also when the first fails.
                listOf(disk.files, disk.copies).map { runCatching { disk.delete(it) } }.forEach { it.getOrThrow() }
            }
        }

    /** Null when it failed or after [wipe]. */
    private suspend fun <T : Any> onDisk(what: String, block: () -> T?): T? =
        withContext(dispatcher) {
            lock.withLock {
                if (wiped) return@withLock null
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // No path and no name: only what was tried.
                    Log.w(TAG, "could not $what (${e::class.simpleName})")
                    null
                }
            }
        }

    private fun openToWrite(file: StoredFile): DiskFile {
        disk.makeFolder(disk.files)
        made += file.name
        return checkNotNull(disk.open(pathOf(file.name), create = true)) { "not made" }
    }

    private fun pathOf(name: String) = "${disk.files}/$name"

    /** The block [index] in the clear; null when it is not there, not whole or not what was written. */
    private fun block(file: StoredFile, source: DiskFile, index: Long): ByteArray? {
        val sealed = sizeOfBlock(file.size, index) + ADDED
        val data = source.read(index * SEALED, sealed)
        if (data.size != sealed) return null
        val nonce = data.copyOf(SALT_BYTES) + index.toBytes()
        return ChaChaPoly.open(file.key, nonce, file.size.toBytes(), data.copyOfRange(SALT_BYTES, sealed))
    }

    private fun seal(file: StoredFile, index: Long, data: ByteArray): ByteArray {
        val salt = random.next(SALT_BYTES)
        return salt + ChaChaPoly.seal(file.key, salt + index.toBytes(), file.size.toBytes(), data)
    }

    private fun blocksOf(size: Long): Long = (size + BLOCK - 1) / BLOCK

    private fun sizeOfBlock(size: Long, index: Long): Int = minOf(BLOCK.toLong(), size - index * BLOCK).toInt()

    private fun sealedSize(size: Long): Long = size + blocksOf(size) * ADDED

    companion object {
        /**
         * A multiple of every chunk size that fits a frame of the link (up to 1 024 B), so what is kept of a file
         * always ends at a chunk. Half of the 16 KiB that a sender may have under way: with a whole one the receiver
         * would wait for the 16th chunk to have a block for the disk, and the sender, after 15 frames of 1 053 B, for
         * the credit that comes with it.
         */
        const val BLOCK = 8 * 1024
        private const val SALT_BYTES = 4
        private const val ADDED = SALT_BYTES + ChaChaPoly.TAG_SIZE
        private const val SEALED = BLOCK + ADDED
        private const val NAME_BYTES = 16
        private const val KEY_BYTES = 32
        private const val NAME_CHARS = "0123456789abcdef"
        private const val COPIES_MS = 10 * 60_000L
        private const val TAG = "Files"
    }
}
