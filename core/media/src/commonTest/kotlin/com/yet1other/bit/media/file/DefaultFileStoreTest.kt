package com.yet1other.bit.media.file

import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.crypto.Sha256
import com.yet1other.bit.domain.file.FileLimits
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultFileStoreTest {
    private val disk = MemoryDisk()

    /** One for all tests: Java refuses a key and nonce that the test before had. */
    private val random
        get() = RANDOM

    private var now = 0L

    private fun TestScope.store() =
        DefaultFileStore(disk, RandomBytes(random::nextBytes), WallClock { now }, StandardTestDispatcher(testScheduler))

    private fun bytes(size: Int) = ByteArray(size) { (it * 31 + it / 256).toByte() }

    private suspend fun FileStore.kept(size: Int): KeptFile {
        disk.contents["/picked"] = bytes(size)
        return assertNotNull(keep("/picked", FileLimits.MAX_BYTES))
    }

    private val onlyFile
        get() = disk.contents.keys.single { it.startsWith("/files/") }

    @Test
    fun aFileComesBackAsItWasAndIsNotReadableOnTheDisk() = runTest {
        val store = store()
        for (size in listOf(1, BLOCK - 1, BLOCK, BLOCK + 1, FileLimits.MAX_BYTES.toInt())) {
            val kept = store.kept(size)
            assertContentEquals(Sha256.hash(bytes(size)), kept.sha256, "$size")
            assertContentEquals(kept.sha256, store.sha256(kept.file))
            assertContentEquals(bytes(size), store.read(kept.file, 0, size))
            val stored = disk.contents.getValue(onlyFile)
            assertEquals(size + (size + BLOCK - 1) / BLOCK * 20, stored.size)
            if (size > 100) assertFalse(stored.toList().windowed(16).contains(bytes(size).take(16)))
            store.delete(listOf(kept.file.name))
        }
        assertEquals(BLOCK + 20, disk.largest, "never whole in memory")
        assertEquals(setOf("/picked"), disk.contents.keys)
    }

    @Test
    fun aRangeIsReadAcrossBlocks() = runTest {
        val store = store()
        val file = store.kept(3 * BLOCK + 5).file
        for ((at, size) in listOf(0 to 10, BLOCK - 3 to 6, 100 to 2 * BLOCK, 3 * BLOCK to 100)) {
            assertContentEquals(
                bytes(3 * BLOCK + 5).drop(at).take(size).toByteArray(),
                store.read(file, at.toLong(), size),
            )
        }
        assertNull(store.read(file, file.size, 1))
        assertNull(store.read(file, -1, 1))
    }

    @Test
    fun whatWasChangedCutOrMovedIsNotRead() = runTest {
        val store = store()
        val file = store.kept(2 * BLOCK + 100).file
        val good = disk.contents.getValue(onlyFile)
        val sealed = BLOCK + 20
        val bad =
            mapOf(
                "one bit" to good.copyOf().also { it[sealed + 5] = (it[sealed + 5].toInt() xor 1).toByte() },
                "cut at a block" to good.copyOf(2 * sealed),
                "cut in a block" to good.copyOf(good.size - 1),
                "longer" to good + 0,
                "blocks changed over" to
                    good.copyOfRange(sealed, 2 * sealed) +
                        good.copyOf(sealed) +
                        good.copyOfRange(2 * sealed, good.size),
                "empty" to ByteArray(0),
            )
        for ((what, content) in bad) {
            disk.contents[onlyFile] = content
            assertNull(store.sha256(file), what)
            assertNull(store.copy(file, "a.txt"), what)
        }
        assertTrue(disk.list(disk.copies).isEmpty())
        // Whoever cuts it and makes the row smaller finds the size in every block.
        disk.contents[onlyFile] = good.copyOf(2 * sealed)
        assertNull(store.sha256(StoredFile(file.name, file.key, 2L * BLOCK)))
        disk.contents[onlyFile] = good
        assertNull(store.sha256(StoredFile(file.name, ByteArray(32), file.size)))
        assertNotNull(store.sha256(file))
    }

    @Test
    fun whatIsNoFileToSendIsNotKept() = runTest {
        val store = store()
        assertNull(store.keep("/none", 10))
        disk.contents["/picked"] = ByteArray(0)
        assertNull(store.keep("/picked", 10))
        disk.contents["/picked"] = bytes(11)
        assertNull(store.keep("/picked", 10))
        disk.contents["/picked"] = bytes(3 * BLOCK)
        disk.free = 100
        assertNull(store.keep("/picked", FileLimits.MAX_BYTES))
        disk.free = Long.MAX_VALUE
        disk.writesLeft = 2
        assertNull(store.keep("/picked", FileLimits.MAX_BYTES))
        assertEquals(setOf("/picked"), disk.contents.keys, "nothing half is left")
    }

    @Test
    fun aFileThatComesInPiecesGoesOnWhereItWasAfterAStop() = runTest {
        val whole = bytes(3 * BLOCK + 10)
        val file = store().reserve(whole.size.toLong())
        fun pieces(from: Int, count: Int) =
            List(count) { whole.copyOfRange(from + it * BLOCK / 4, minOf(from + (it + 1) * BLOCK / 4, whole.size)) }

        val first = assertNotNull(store().write(file))
        assertEquals(0, first.kept)
        assertTrue(pieces(0, 5).all { first.append(it) })
        assertEquals(BLOCK.toLong(), first.kept, "the fifth piece is not on the disk yet")

        // The app dies, and the block it was writing is torn.
        disk.contents[onlyFile] = disk.contents.getValue(onlyFile) + ByteArray(1_000)
        val store = store()
        assertNull(store.sha256(file))
        val second = assertNotNull(store.write(file))
        assertEquals(BLOCK.toLong(), second.kept)
        assertTrue(pieces(BLOCK, 9).all { second.append(it) })
        assertEquals(file.size, second.kept)
        assertContentEquals(Sha256.hash(whole), store.sha256(file))
        assertEquals(file.size, store.write(file)?.kept, "and a whole one stays whole")
        assertNotNull(store.sha256(file))
        assertFalse(second.append(byteArrayOf(1)), "more than it has")
    }

    @Test
    fun aWriterStopsWhenItsFileIsDeletedOrTheDiskIsFull() = runTest {
        val store = store()
        val file = store.reserve(3L * BLOCK)
        val writer = assertNotNull(store.write(file))
        store.delete(listOf(file.name))
        assertFalse(writer.append(bytes(BLOCK)))
        assertTrue(disk.contents.isEmpty(), "it does not come back")

        val again = assertNotNull(store.write(file))
        disk.writesLeft = 1
        assertTrue(again.append(bytes(BLOCK)))
        assertFalse(again.append(bytes(BLOCK)))
        disk.writesLeft = 9
        assertFalse(again.append(bytes(BLOCK)), "a hole would follow")
        val third = assertNotNull(store.write(file))
        assertEquals(BLOCK.toLong(), third.kept)
        assertTrue(third.append(bytes(2 * BLOCK)), "the same block once more")
    }

    @Test
    fun aBlockWrittenOnceMoreHasAnotherNonce() = runTest {
        val store = store()
        val file = store.reserve(1)
        val sealed =
            List(2) {
                assertTrue(assertNotNull(store.write(file)).append(byteArrayOf(5)))
                disk.contents.remove("/files/${file.name}")!!.toList()
            }
        assertTrue(sealed[0].take(4) != sealed[1].take(4) && sealed[0].drop(4) != sealed[1].drop(4))
    }

    @Test
    fun theReadableCopyHasACleanNameAndAFolderOfItsOwn() = runTest {
        val store = store()
        val file = store.kept(BLOCK + 1).file
        val a = assertNotNull(store.copy(file, "../../map.pdf"))
        val b = assertNotNull(store.copy(file, "map.pdf"))
        assertTrue(a != b && listOf(a, b).all { Regex("/copies/[0-9a-f]{32}/map\\.pdf").matches(it) })
        assertContentEquals(bytes(BLOCK + 1), disk.contents[a])
        assertNull(store.copy(file, ".."))
        disk.free = 10
        assertNull(store.copy(file, "map.pdf"))
    }

    @Test
    fun theCopiesOfAFileGoWithItAndThoseOfOthersStay() = runTest {
        val store = store()
        val (gone, other) = List(2) { store.kept(5).file }
        val copies = List(2) { assertNotNull(store.copy(gone, "map.pdf")) }
        val stays = assertNotNull(store.copy(other, "map.pdf"))

        store.delete(listOf(gone.name))

        assertTrue(copies.none { it in disk.contents })
        assertTrue(stays in disk.contents)
        assertNull(store.copy(gone, "map.pdf"))
        store.delete(listOf(gone.name))
        store.delete(listOf(other.name))
        assertTrue(disk.list(disk.copies).isEmpty())
    }

    @Test
    fun theCopiesGoAtTheStartAndTenMinutesAfterTheAppWasLeft() = runTest {
        disk.contents["/copies/old/a"] = byteArrayOf(1)
        val store = store()
        val visible = MutableStateFlow(true)
        backgroundScope.launch { store.follow(visible) }
        runCurrent()
        assertTrue(disk.list(disk.copies).isEmpty())
        val file = store.kept(1).file

        store.copy(file, "a")
        advanceTimeBy(60 * 60_000L)
        assertEquals(1, disk.list(disk.copies).size, "not while it is open")
        visible.value = false
        advanceTimeBy(9 * 60_000L)
        visible.value = true
        advanceTimeBy(9 * 60_000L)
        assertEquals(1, disk.list(disk.copies).size)
        visible.value = false
        advanceTimeBy(10 * 60_000L + 1)
        assertTrue(disk.list(disk.copies).isEmpty())

        // The phone slept: the time went on, the delay did not.
        visible.value = true
        runCurrent()
        store.copy(file, "a")
        visible.value = false
        advanceTimeBy(1_000)
        now += 10 * 60_000L
        visible.value = true
        runCurrent()
        assertTrue(disk.list(disk.copies).isEmpty())
    }

    @Test
    fun filesWithoutARowGoButNotTheNewOnes() = runTest {
        val old = store()
        val (a, b) = List(2) { old.kept(1).file.name }
        val store = store()
        val new = store.kept(1).file.name
        store.keepOnly(setOf(a))
        assertEquals(setOf(a, new), disk.list(disk.files).toSet())
        assertFalse(b in disk.list(disk.files))
        store.delete(listOf("../picked"))
        assertTrue("/picked" in disk.contents, "a name is never a path")
    }

    @Test
    fun aDeleteSaysWhichFilesAreGone() = runTest {
        var stuck = ""
        val disk =
            object : FileDisk by disk {
                override fun delete(path: String) = if (path.endsWith(stuck)) error("stuck") else disk.delete(path)
            }
        val store =
            DefaultFileStore(
                disk,
                RandomBytes(random::nextBytes),
                WallClock { now },
                StandardTestDispatcher(testScheduler),
            )
        val (a, b, c) = List(3) { store.kept(1).file.name }
        stuck = b
        assertEquals(setOf(a, c), store.delete(listOf(a, b, c)))
        assertEquals(listOf(b), disk.list(disk.files))
        stuck = "nothing"
        assertEquals(setOf(a, b), store.delete(listOf(a, b)), "also one that was gone before")
        store.wipe()
        assertEquals(emptySet(), store.delete(listOf(c)))
    }

    @Test
    fun afterAWipeNothingIsLeftAndNothingComesBack() = runTest {
        val store = store()
        val file = store.kept(BLOCK).file
        store.copy(file, "a")
        val coming = store.reserve(2L * BLOCK)
        val writer = assertNotNull(store.write(coming))
        assertTrue(writer.append(bytes(BLOCK)))

        store.wipe()

        assertEquals(setOf("/picked"), disk.contents.keys)
        assertFalse(writer.append(bytes(BLOCK)))
        assertNull(store.write(coming))
        assertNull(store.keep("/picked", FileLimits.MAX_BYTES))
        assertNull(store.copy(file, "a"))
        assertEquals(setOf("/picked"), disk.contents.keys)
        store.wipe()
    }

    @Test
    fun aWipeThatLeavesSomethingFailsButDeletesTheRest() = runTest {
        val stuck =
            object : FileDisk by disk {
                override fun delete(path: String) = if (path == files) error("stuck") else disk.delete(path)
            }
        disk.contents["/copies/x/a"] = byteArrayOf(1)
        val store =
            DefaultFileStore(
                stuck,
                RandomBytes(random::nextBytes),
                WallClock { now },
                StandardTestDispatcher(testScheduler),
            )
        assertFailsWith<IllegalStateException> { store.wipe() }
        assertTrue(disk.contents.isEmpty())
    }

    private companion object {
        const val BLOCK = DefaultFileStore.BLOCK
        val RANDOM = Random(1)
    }
}
