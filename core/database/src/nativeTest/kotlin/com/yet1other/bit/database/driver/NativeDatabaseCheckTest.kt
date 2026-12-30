package com.yet1other.bit.database.driver

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import cnames.structs.sqlite3
import co.touchlab.sqliter.sqlite3.SQLITE_OK
import co.touchlab.sqliter.sqlite3.sqlite3_close_v2
import co.touchlab.sqliter.sqlite3.sqlite3_open
import com.yet1other.bit.database.failure.databaseCode
import com.yet1other.bit.database.health.FileCondition
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

/** The check over real files of the app's driver (ADR-006). */
@OptIn(ExperimentalForeignApi::class, ExperimentalAtomicApi::class)
class NativeDatabaseCheckTest {
    private val files = NSFileManager.defaultManager
    private val folder = NSTemporaryDirectory() + "check-" + NSUUID().UUIDString
    private val path = "$folder/$DATABASE_NAME"

    init {
        files.createDirectoryAtPath(folder, true, null, null)
    }

    @AfterTest
    fun tearDown() {
        files.removeItemAtPath(folder, null)
    }

    private fun condition(at: String = path) = readAll(at, testKey(), AtomicBoolean(false))

    private fun SqlDriver.one(sql: String): String? =
        executeQuery(null, sql, { QueryResult.Value(if (it.next().value) it.getString(0) else null) }, 0).value

    private fun SqlDriver.fill(from: Int, to: Int, bytes: Int) {
        for (key in from..to) execute(
            null,
            "INSERT INTO setting(key, value) VALUES ('$key', hex(randomblob($bytes)))",
            0,
        )
    }

    private fun bytes(path: String): ByteArray {
        val data = NSData.dataWithContentsOfFile(path) ?: return ByteArray(0)
        return ByteArray(data.length.toInt()).also { all ->
            if (all.isNotEmpty()) all.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        }
    }

    private fun write(content: ByteArray, to: String = path) = content.usePinned {
        assertTrue(NSData.create(bytes = it.addressOf(0), length = content.size.toULong()).writeToFile(to, true))
    }

    /**
     * One byte in the middle of each page: in a text, in an index, in a page that only holds the end of a long text, in
     * the map of the pages.
     */
    @Test
    fun aTornPageInUseIsAlwaysFoundAndTheFileStays() {
        val free =
            nativeDriver(folder, testKey()).run {
                fill(1, 200, bytes = 60)
                fill(201, 220, bytes = 9_000)
                execute(null, "DELETE FROM setting WHERE CAST(key AS INTEGER) BETWEEN 210 AND 215", 0)
                one("PRAGMA wal_checkpoint(TRUNCATE)")
                one("PRAGMA freelist_count")!!.toInt().also { close() }
            }
        assertEquals(FileCondition.Whole, condition())
        val whole = bytes(path)
        val passed =
            (0 until whole.size / PAGE).filter { page ->
                val torn = whole.copyOf().also { it[page * PAGE + PAGE / 2]++ }
                write(torn)
                val condition = condition()
                assertContentEquals(torn, bytes(path), "page $page")
                assertNotEquals(FileCondition.Unknown, condition, "page $page can be read")
                if (queried() != null) assertEquals(FileCondition.Damaged, condition, "page $page stops a query")
                condition == FileCondition.Whole
            }
        assertTrue(free > 10)
        assertTrue(passed.size <= free, "only pages that are not in use: ${passed.size} of $free")
        write(whole)
        assertEquals(FileCondition.Whole, condition())
    }

    /**
     * Each page in turn. SQLite has three different rows for it, and one of them, for the map of the pages, is the same
     * as for a torn one.
     */
    @Test
    fun aPageThatCannotBeReadIsNeverCalledDamaged() {
        nativeDriver(folder, testKey()).run {
            fill(1, 200, bytes = 60)
            fill(201, 220, bytes = 9_000)
            execute(null, "DELETE FROM setting WHERE CAST(key AS INTEGER) BETWEEN 210 AND 215", 0)
            close()
        }
        val pages = bytes(path).size / PAGE
        val rows = mutableSetOf<String>()
        val unknown =
            (0 until pages).count { page ->
                withUnreadablePage(page) {
                    try {
                        val row =
                            readOnly(path, testKey()) { db -> rows(db, "PRAGMA quick_check(1)").single().single()!! }
                        rows += ROWS.filter { it in row }
                    } catch (e: SqliteRefused) {
                        // The pages with the schema: no row at all.
                        assertEquals("SQLITE_IOERR", e.code)
                    }
                    val condition = condition()
                    assertNotEquals(FileCondition.Damaged, condition, "page $page")
                    condition == FileCondition.Unknown
                }
            }
        assertEquals(ROWS, rows)
        assertTrue(unknown > pages / 2, "$unknown of $pages")
        assertEquals(FileCondition.Whole, condition())
    }

    /** The map of the pages, which SQLite itself needs to find room: page 2. */
    @Test
    fun aTornMapOfThePagesIsDamage() {
        nativeDriver(folder, testKey()).run {
            fill(1, 200, bytes = 60)
            close()
        }
        write(bytes(path).also { it[PAGE + PAGE / 2]++ })
        assertTrue(
            "Failed to read ptrmap" in
                readOnly(path, testKey()) { db -> rows(db, "PRAGMA quick_check(1)").single().single()!! },
        )
        assertEquals(FileCondition.Damaged, condition())
    }

    /**
     * A letter that became another one breaks no order and no index, so SQLite alone finds it right. The HMAC of the
     * page does not.
     */
    @Test
    fun aChangedLetterIsFoundOnlyByTheHmac() {
        plaintext(path)
        val plain = bytes(path)
        // The only row is a text at the end of the last page.
        assertEquals("row", plain.takeLast(3).toByteArray().decodeToString())
        write(plain.copyOf().also { it[plain.lastIndex]++ })
        assertEquals(listOf("ok", "rox"), readPlain("PRAGMA quick_check(1)", "SELECT value FROM kept"))

        files.removeItemAtPath(path, null)
        nativeDriver(folder, testKey()).run {
            execute(null, "INSERT INTO setting(key, value) VALUES ('long', '${"a".repeat(3 * PAGE)}')", 0)
            close()
        }
        // Its last pages have nothing but the text.
        val whole = bytes(path)
        val last = whole.size - PAGE / 2
        write(whole.copyOf().also { it[last]++ })
        assertEquals(FileCondition.Damaged, condition())
    }

    /** What the app wrote last is in the log and not in the file. */
    @Test
    fun theLogIsReadTooWhileTheAppGoesOnWriting() {
        val driver = nativeDriver(folder, testKey())
        driver.fill(1, 300, bytes = 500)
        assertEquals(FileCondition.Whole, condition())
        driver.fill(301, 310, bytes = 500)
        assertEquals("310", driver.one("SELECT count(*) FROM setting"))

        // As after a restart: the file and its log, without the index that a process makes for itself.
        val other = "$folder/other"
        files.createDirectoryAtPath(other, true, null, null)
        for (side in listOf("", "-wal")) write(bytes(path + side), "$other/$DATABASE_NAME$side")
        assertTrue(bytes("$path-wal").isNotEmpty())
        driver.close()
        assertEquals(FileCondition.Whole, condition("$other/$DATABASE_NAME"))
    }

    @Test
    fun aStoppedCheckAndAMissingFileSayNothing() {
        nativeDriver(folder, testKey()).run {
            fill(1, 2_000, bytes = 1_000)
            close()
        }
        assertEquals(FileCondition.Whole, condition())
        assertEquals(FileCondition.Unknown, readAll(path, testKey(), AtomicBoolean(true)))

        assertEquals(FileCondition.Unknown, condition("$folder/none.db"))
        assertFalse(files.fileExistsAtPath("$folder/none.db"))
    }

    private fun readPlain(vararg queries: String) = memScoped {
        val db = alloc<CPointerVar<sqlite3>>()
        check(sqlite3_open(path, db.ptr) == SQLITE_OK)
        queries.map { rows(db.value!!, it).single().single() }.also { sqlite3_close_v2(db.value) }
    }

    private fun queried(): String? {
        val driver = nativeDriver(folder, testKey())
        return try {
            driver.one("SELECT sum(length(value)) FROM setting")
            driver.one("SELECT count(key) FROM setting WHERE key > ''")
            null
        } catch (e: Exception) {
            e.databaseCode()
        } finally {
            driver.close()
        }
    }

    private companion object {
        const val PAGE = 4096
        val ROWS = setOf("unable to get the page. error code=266", "failed to get page", "Failed to read ptrmap")
    }
}
