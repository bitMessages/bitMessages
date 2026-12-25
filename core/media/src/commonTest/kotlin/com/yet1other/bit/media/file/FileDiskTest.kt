package com.yet1other.bit.media.file

import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.crypto.Sha256
import com.yet1other.bit.domain.file.FileLimits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What every platform's disk has to do, and the store over it. */
abstract class FileDiskTest {
    /** Over an empty folder of the test. */
    protected abstract val disk: FileDisk

    @AfterTest
    fun clean() = listOf(disk.files, disk.copies).forEach(disk::delete)

    @Test
    fun aFileIsWrittenReadCutAndDeleted() {
        val path = "${disk.files}/a"
        assertEquals(emptyList(), disk.list(disk.files))
        assertNull(disk.open(path))
        disk.delete(path)
        disk.makeFolder(disk.files)
        disk.makeFolder(disk.files)
        val file = assertNotNull(disk.open(path, create = true))
        file.write(0, byteArrayOf(1, 2, 3))
        file.write(2, byteArrayOf(4, 5))
        file.sync()
        assertEquals(4, file.size())
        assertContentEquals(byteArrayOf(2, 4, 5), file.read(1, 100))
        assertContentEquals(ByteArray(0), file.read(4, 1))
        file.truncate(1)
        file.close()
        val again = assertNotNull(disk.open(path, create = true))
        assertContentEquals(byteArrayOf(1), again.read(0, 9), "making it again leaves it as it is")
        again.close()
        assertEquals(listOf("a"), disk.list(disk.files))
        disk.delete(disk.files)
        assertNull(disk.open(path))
        assertTrue(disk.freeBytes() > 0)
    }

    @Test
    fun theStoreKeepsCopiesAndWipes() = runTest {
        val random = Random(2) // Java refuses a key and nonce that another test had
        val store = DefaultFileStore(disk, RandomBytes(random::nextBytes), WallClock { 0 }, Dispatchers.Default)
        val data = ByteArray(FileLimits.MAX_BYTES.toInt()) { (it * 7).toByte() }
        disk.makeFolder(disk.copies)
        val picked = "${disk.copies}/picked"
        assertNotNull(disk.open(picked, create = true)).use { it.write(0, data) }

        val kept = assertNotNull(store.keep(picked, FileLimits.MAX_BYTES))
        assertContentEquals(Sha256.hash(data), kept.sha256)
        val copy = assertNotNull(store.copy(kept.file, "a".repeat(247) + "\uD83D\uDE00.pdf"))
        assertContentEquals(data, disk.open(copy)?.use { it.read(0, data.size + 1) })

        store.wipe()
        assertNull(disk.open(copy))
        assertEquals(emptyList(), disk.list(disk.files) + disk.list(disk.copies))
    }
}
