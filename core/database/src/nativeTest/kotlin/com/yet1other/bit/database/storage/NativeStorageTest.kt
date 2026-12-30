package com.yet1other.bit.database.storage

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DATABASE_NAME
import com.yet1other.bit.database.driver.nativeDriver
import com.yet1other.bit.database.driver.testKey
import com.yet1other.bit.database.message.model.NewPhoto
import com.yet1other.bit.database.saved.model.NewSaved
import com.yet1other.bit.database.saved.model.NewSavedPhoto
import com.yet1other.bit.database.storage.model.ContentKind
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID

/** The space of the encrypted database on the disk before and after a clear (ADR-063 §3). */
@OptIn(ExperimentalForeignApi::class)
class NativeStorageTest {
    private val files = NSFileManager.defaultManager
    private val folder = NSTemporaryDirectory() + "storage-" + NSUUID().UUIDString
    private val path = "$folder/$DATABASE_NAME"

    init {
        files.createDirectoryAtPath(folder, true, null, null)
    }

    @AfterTest
    fun tearDown() {
        files.removeItemAtPath(folder, null)
    }

    private fun size(path: String): Long =
        (files.attributesOfItemAtPath(path, null)?.get(NSFileSize) as NSNumber?)?.longLongValue ?: 0

    private fun onDisk() = size(path) + size("$path-wal")

    private fun SqlDriver.one(sql: String): String? =
        executeQuery(null, sql, { QueryResult.Value(if (it.next().value) it.getString(0) else null) }, 0).value

    private fun photos(from: Int, count: Int) =
        List(count) {
            val n = from + it
            NewSavedPhoto(
                NewSaved(ByteArray(16) { i -> if (i == 0) n.toByte() else 1 }, "", n.toLong(), null),
                NewPhoto(4, 3, "blur", null),
                ByteArray(PHOTO) { n.toByte() },
            )
        }

    @Test
    fun theFileGetsSmallerAndTheNumbersFollow() = runTest {
        val driver = nativeDriver(folder, testKey())
        val database = AppDatabase(driver)
        val saved = DatabaseDaos.create(database, AppDispatchers()).saved
        val storage = DatabaseDaos.storage(database, driver, AppDispatchers())
        val empty = storage.amounts()
        assertEquals(emptyList(), empty.contents)
        assertTrue(empty.other in 100_000L..onDisk(), "the schema and the log: ${empty.other}")

        saved.insertPhotos(photos(0, 100))
        val full = storage.amounts()
        assertEquals(100L * PHOTO, full.contents.single().bytes)
        storage.giveBack()
        assertTrue(onDisk() > 100L * PHOTO)

        do {
            val batch = storage.removeBatch(ContentKind.SAVED)
        } while (batch.items > 0)
        assertTrue(onDisk() > 100L * PHOTO, "a delete alone gives nothing back")
        storage.giveBack(atLeast = 1_000_000)
        assertTrue(onDisk() > 100L * PHOTO, "not worth it")

        // Others write meanwhile.
        val writes = async {
            repeat(20) {
                saved.insert(
                    listOf(NewSaved(ByteArray(16) { i -> if (i == 1) it.toByte() else 9 }, "text $it", 500, null)),
                )
            }
        }
        storage.giveBack()
        writes.await()
        storage.giveBack()

        assertEquals("0", driver.one("PRAGMA freelist_count"))
        assertTrue(onDisk() < 1_000_000, "${onDisk()}")
        assertEquals("ok", driver.one("PRAGMA integrity_check"))
        val left = storage.amounts()
        assertEquals(emptyList(), left.contents)
        assertTrue(left.other in 100_000L..onDisk() + 100_000, "${left.other} of ${onDisk()}")
        assertEquals("120", driver.one("SELECT CAST(count(*) AS TEXT) FROM saved_message"))
        driver.close()
    }

    private companion object {
        const val PHOTO = 100_000
    }
}
