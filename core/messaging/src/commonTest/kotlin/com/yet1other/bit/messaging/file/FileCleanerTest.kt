package com.yet1other.bit.messaging.file

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.saved.model.NewSaved
import com.yet1other.bit.database.saved.model.NewSavedFile
import com.yet1other.bit.media.file.DefaultFileStore
import com.yet1other.bit.media.file.FileDisk
import com.yet1other.bit.messaging.sim.FailingDriver
import com.yet1other.bit.messaging.sim.SimDisk
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** The disk follows the rows (ADR-049 §4), over a real database. */
@OptIn(ExperimentalCoroutinesApi::class)
class FileCleanerTest {
    private class Fixture(val test: TestScope) {
        private val dispatcher = StandardTestDispatcher(test.testScheduler)
        val driver = FailingDriver((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver)
        val daos =
            DatabaseDaos.create(
                AppDatabase(driver),
                AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher),
            )
        val disk = SimDisk()
        private val random = Random(1)
        private var job: Job? = null

        /** The disk does not delete this one. */
        var stuck = ""

        /** The app starts, with a store of its own as each start has. */
        fun start() {
            job?.cancel()
            val held =
                object : FileDisk by disk {
                    override fun delete(path: String) =
                        if (path.endsWith("/$stuck")) error("stuck") else disk.delete(path)
                }
            val store = DefaultFileStore(held, { random.nextBytes(it) }, { 0 }, dispatcher)
            job = test.backgroundScope.launch { FileCleaner(daos.files, store).run() }
            test.runCurrent()
        }

        fun onDisk() = disk.list(disk.files).sorted()

        fun put(vararg names: String) = names.forEach { disk.contents["${disk.files}/$it"] = byteArrayOf(1) }

        suspend fun row(n: Int, name: String) =
            daos.saved.insertFile(
                NewSavedFile(
                    NewSaved(ByteArray(16) { n.toByte() }, "", atMs = n.toLong(), from = null),
                    "a.pdf",
                    1,
                    name,
                    ByteArray(32),
                ),
            )

        suspend fun delete(n: Int) = daos.saved.delete(listOf(ByteArray(16) { n.toByte() }))
    }

    @Test
    fun whatACrashLeftGoesAtTheStartAndAFileWithARowStays() = runTest {
        with(Fixture(this)) {
            put("aa", "bb", "cc")
            row(1, "aa")
            row(2, "bb")
            delete(2)

            start()

            assertEquals(listOf("aa"), onDisk(), "no row for cc, and the row of bb went while nobody looked")
            assertEquals(setOf("aa"), daos.files.storedNames())
        }
    }

    @Test
    fun aFileGoesWithItsRowWhileTheAppRuns() = runTest {
        with(Fixture(this)) {
            put("aa", "bb")
            row(1, "aa")
            row(2, "bb")
            start()
            assertEquals(listOf("aa", "bb"), onDisk())

            delete(1)
            runCurrent()

            assertEquals(listOf("bb"), onDisk())
        }
    }

    /** Only the list knows its name after its row went. */
    @Test
    fun aFileThatCannotBeDeletedStaysOnTheListForTheNextTurn() = runTest {
        with(Fixture(this)) {
            put("aa", "bb", "cc")
            row(1, "aa")
            row(2, "bb")
            row(3, "cc")
            start()
            stuck = "aa"
            delete(1)
            delete(2)
            runCurrent()
            assertEquals(listOf("aa", "cc"), onDisk())
            assertEquals(listOf("aa"), daos.files.left().first())

            stuck = ""
            delete(3)
            runCurrent()
            assertEquals(emptyList(), onDisk())
            assertEquals(emptyList(), daos.files.left().first())
        }
    }

    /**
     * A disk that is full refuses the last write; the file is gone all the same, and the next rows are still followed.
     */
    @Test
    fun aDatabaseThatRefusesDoesNotEndIt() = runTest {
        with(Fixture(this)) {
            put("aa", "bb")
            row(1, "aa")
            row(2, "bb")
            start()
            driver.fails = { "DELETE FROM file_left" in it }
            delete(1)
            advanceTimeBy(5_000)
            assertEquals(listOf("bb"), onDisk())

            driver.works()
            advanceTimeBy(60_000)
            delete(2)
            runCurrent()

            assertEquals(emptyList(), onDisk())
        }
    }
}
