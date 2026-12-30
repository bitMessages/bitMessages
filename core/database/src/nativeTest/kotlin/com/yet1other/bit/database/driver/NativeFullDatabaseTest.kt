package com.yet1other.bit.database.driver

import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.db.QueryResult
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.failure.databaseCode
import com.yet1other.bit.database.failure.isDatabaseRefusal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID

/**
 * SQLite's own SQLITE_FULL on the app's driver: the write fails as a whole, and the same driver works on once there is
 * room.
 */
@OptIn(ExperimentalForeignApi::class)
class NativeFullDatabaseTest {

    @Test
    fun aFullDatabaseLosesTheWriteOnly() = runTest {
        val dir = NSTemporaryDirectory() + NSUUID().UUIDString
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        val driver = nativeDriver(dir, testKey())
        val database = AppDatabase(driver)
        suspend fun value(key: String) = database.settingQueries.valueOf(key).awaitAsOneOrNull()

        // In a transaction, so it is the connection that writes.
        suspend fun pages(max: Int) = database.transaction {
            driver.executeQuery(null, "PRAGMA max_page_count = $max", { QueryResult.Value(it.next().value) }, 0)
        }
        database.settingQueries.put("small", "1")
        pages(1) // SQLite takes the size it has now

        val big = "x".repeat(200_000)
        assertEquals(
            "SQLITE_FULL",
            assertFailsWith<Exception> { database.settingQueries.put("big", big) }.databaseCode(),
        )
        val inTransaction =
            assertFailsWith<Exception> {
                database.transaction {
                    database.settingQueries.put("small", "2")
                    database.settingQueries.put("big", big)
                }
            }
        assertTrue(inTransaction.isDatabaseRefusal(), "$inTransaction")
        assertNull(driver.currentTransaction())
        assertEquals("1", value("small"))

        pages(1_000_000)
        database.transaction { database.settingQueries.put("big", big) }
        assertEquals(big, value("big"))
        driver.close()
        NSFileManager.defaultManager.removeItemAtPath(dir, null)
    }
}
