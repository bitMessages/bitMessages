package com.yet1other.bit.database.driver

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.failure.databaseCode
import com.yet1other.bit.database.failure.isDatabaseRefusal
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.posix.memcpy

/** The app's own driver over our SQLCipher: what is on the disk, and who can read it (ADR-006). */
@OptIn(ExperimentalForeignApi::class)
class NativeCipherTest {
    private val files = NSFileManager.defaultManager
    private val folder = NSTemporaryDirectory() + "cipher-" + NSUUID().UUIDString
    private val path = "$folder/$DATABASE_NAME"
    private val hex = testKey().raw().decodeToString().drop(2).dropLast(1)

    init {
        files.createDirectoryAtPath(folder, true, null, null)
    }

    @AfterTest
    fun tearDown() {
        files.removeItemAtPath(folder, null)
    }

    private fun SqlDriver.one(sql: String): String? =
        executeQuery(null, sql, { QueryResult.Value(if (it.next().value) it.getString(0) else null) }, 0).value

    private fun SqlDriver.put(key: String) = execute(null, "INSERT INTO setting(key, value) VALUES ('$key', '$key')", 0)

    private fun bytes(path: String): ByteArray {
        val data = NSData.dataWithContentsOfFile(path) ?: return ByteArray(0)
        val bytes = ByteArray(data.length.toInt())
        if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        return bytes
    }

    private operator fun ByteArray.contains(text: String) = text in decodeToString()

    @Test
    fun nothingOfTheDatabaseIsOnTheDiskInTheClear() {
        val driver = nativeDriver(folder, testKey())
        driver.put(MARK)

        assertTrue(bytes("$path-wal").isNotEmpty())
        assertFalse(MARK in bytes("$path-wal"), "the WAL")
        driver.close()
        val file = bytes(path)
        assertFalse(MARK in file, "the file")
        assertFalse("SQLite format 3" in file, "the header")
        assertFalse("CREATE TABLE" in file, "the schema")

        nativeDriver(folder, testKey()).run {
            assertEquals(MARK, one("SELECT value FROM setting WHERE key = '$MARK'"))
            close()
        }
    }

    /** Asked on the connection that reads and on the one that writes: each is opened, and unlocked, by itself. */
    @Test
    fun everyConnectionHasTheCipherTheForeignKeysAndTheFullSync() = runTest {
        val driver = nativeDriver(folder, testKey())
        fun asked() =
            listOf(
                    "cipher_version",
                    "foreign_keys",
                    "journal_mode",
                    "synchronous",
                    "auto_vacuum",
                    "checkpoint_fullfsync",
                )
                .map { driver.one("PRAGMA $it") }

        val reader = asked()
        val writer = AppDatabase(driver).transactionWithResult { asked() }
        driver.close()

        for (connection in listOf(reader, writer)) {
            assertTrue(connection.first().orEmpty().startsWith("4."), "$connection")
            assertEquals(listOf<String?>("1", "wal", "2", "2", "1"), connection.drop(1))
        }
    }

    /**
     * Nobody asks for it yet. The pragma frees one page a step, so it has to be read to its end; in a transaction it is
     * on the connection that writes.
     */
    @Test
    fun theFileGetsSmallerAfterADeleteWhenAsked() = runTest {
        val driver = nativeDriver(folder, testKey())
        val database = AppDatabase(driver)
        driver.put(MARK)
        for (key in 1..CONTENTS) driver.execute(
            null,
            "INSERT INTO setting(key, value) VALUES ('$key', hex(randomblob(50000)))",
            0,
        )
        fun checkpoint() =
            driver
                .executeQuery(null, "PRAGMA wal_checkpoint(TRUNCATE)", { QueryResult.Value(it.next().value) }, 0)
                .value
        checkpoint()
        val full = bytes(path).size

        driver.execute(null, "DELETE FROM setting WHERE key <> '$MARK'", 0)
        checkpoint()
        assertEquals(full, bytes(path).size, "a delete alone gives nothing back")
        database.transactionWithResult {
            driver.executeQuery(
                null,
                "PRAGMA incremental_vacuum",
                {
                    while (it.next().value) Unit
                    QueryResult.Unit
                },
                0,
            )
        }
        checkpoint()

        val left = bytes(path).size
        assertTrue(full > CONTENTS * 100_000 && left < full / 4, "$full -> $left")
        assertEquals("ok", driver.one("PRAGMA integrity_check"))
        assertEquals(MARK, driver.one("SELECT value FROM setting"))
        driver.close()
    }

    @Test
    fun aWrongKeyOpensNothingChangesNothingAndIsInNoError() {
        nativeDriver(folder, testKey()).run {
            put(MARK)
            close()
        }
        val before = bytes(path)

        val errors =
            listOf(
                assertFails { nativeDriver(folder, testKey(2)).one("SELECT count(*) FROM setting") },
                assertFails { nativeDriver(folder, testKey(2)).put("another") },
                assertFails { readSavedToKeep(path, testKey(2)) },
            )

        val wrong = testKey(2).raw().decodeToString().drop(2).dropLast(1)
        for (error in errors) {
            assertEquals(
                "SQLITE_NOTADB",
                if (error is SqliteRefused) error.code else (error as Exception).databaseCode(),
            )
            assertFalse((error as Exception).isDatabaseRefusal(), "a query must not wait for the key to become right")
            assertFalse(wrong in error.stackTraceToString() || hex in error.stackTraceToString(), "no key in an error")
        }
        assertContentEquals(before, bytes(path))
        nativeDriver(folder, testKey()).run {
            assertEquals(MARK, one("SELECT value FROM setting"))
            close()
        }
    }

    /**
     * What a phone from before the encryption has. Its key would be taken and the file read as garbage, not as an empty
     * database.
     */
    @Test
    fun aDatabaseInTheClearIsNotOpenedAndStaysAsItIs() {
        plaintext(path)
        val before = bytes(path)

        assertFails { nativeDriver(folder, testKey()).one("SELECT count(*) FROM setting") }

        assertContentEquals(before, bytes(path))
        assertEquals(DatabaseHeader.PLAINTEXT, FileOnDisk(path).header())
    }

    /**
     * What a power loss can leave: part of a page is of another time, so its HMAC is wrong. The launch reads the first
     * page only.
     */
    @Test
    fun aTornPageShowsAtTheLaunchOrAtTheQueryThatReadsItAndTheFileStays() {
        nativeDriver(folder, testKey()).run {
            for (key in 1..CONTENTS) execute(
                null,
                "INSERT INTO setting(key, value) VALUES ('$key', hex(randomblob(5000)))",
                0,
            )
            close()
        }
        val whole = bytes(path)
        val answers =
            (0 until whole.size / PAGE).map { page ->
                val torn =
                    whole.copyOf().also { it[page * PAGE + PAGE / 2] = (it[page * PAGE + PAGE / 2] + 1).toByte() }
                write(torn)
                val version = FileOnDisk(path).version(testKey())
                val query = if (version == StoredVersion.Unreadable) null else queried()
                assertContentEquals(torn, bytes(path), "page $page")
                version to query
            }

        assertEquals(StoredVersion.Unreadable, answers.first().first)
        val later = answers.drop(1)
        assertTrue(later.all { it.first is StoredVersion.Found })
        assertEquals(setOf(null, "SQLITE_CORRUPT"), later.map { it.second }.toSet(), "only what the query reads")
    }

    /** The code of the error, or null. */
    private fun queried(): String? {
        val driver = nativeDriver(folder, testKey())
        return try {
            driver.one("SELECT sum(length(value)) FROM setting")
            null
        } catch (e: Exception) {
            e.databaseCode()
        } finally {
            driver.close()
        }
    }

    private fun write(content: ByteArray) = content.usePinned {
        assertTrue(NSData.create(bytes = it.addressOf(0), length = content.size.toULong()).writeToFile(path, true))
    }

    @Test
    fun theKeyPrintsNothing() {
        assertEquals("DatabaseKey(***)", testKey().toString())
        assertFails { DatabaseKey(ByteArray(31)) }
        assertEquals(
            "x'${"0102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f20"}'",
            testKey().raw().decodeToString(),
        )
        assertFails("plain SQLite answers with nothing") { checkCipher(null) }
        assertFails { checkCipher("") }
    }

    private companion object {
        const val MARK = "PLAINTEXTMARK"
        const val CONTENTS = 20
        const val PAGE = 4096
    }
}
