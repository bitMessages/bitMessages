package com.yet1other.bit.database.driver

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.yet1other.bit.database.AppDatabase
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID

/**
 * The review's case on the real native driver: driver A has used only its reader pool when the files are deleted and
 * driver B makes a new database at the path. Unsealed, A's first write would open a writer connection on B's file.
 */
@OptIn(ExperimentalForeignApi::class)
class NativeDatabaseGateTest {

    @Test
    fun a_sealed_native_driver_never_opens_the_new_database() {
        val dir = NSTemporaryDirectory() + NSUUID().UUIDString
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        val gate = DatabaseGate()
        val old = (gate.wrap { DriverResult.Ok(nativeDriver(dir, testKey())) }.create() as DriverResult.Ok).driver
        old.executeQuery(
            null,
            "SELECT count(*) FROM sqlite_master",
            { c ->
                c.next()
                QueryResult.Value(c.getLong(0))
            },
            0,
        )

        gate.seal()
        deleteDatabaseFiles("$dir/$DATABASE_NAME")
        val fresh = nativeDriver(dir, testKey())
        val before = tableCount(fresh)

        assertFailsWith<CancellationException> { old.execute(null, "CREATE TABLE leaked(x INTEGER)", 0) }
        assertEquals(before, tableCount(fresh))
        fresh.close()
        NSFileManager.defaultManager.removeItemAtPath(dir, null)
    }

    /** The real driver tells of the end of each transaction; else the wait would take its whole second. */
    @Test
    fun a_gate_whose_transactions_have_ended_is_idle_at_once() = runBlocking {
        val dir = NSTemporaryDirectory() + NSUUID().UUIDString
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        val gate = DatabaseGate()
        val driver = (gate.wrap { DriverResult.Ok(nativeDriver(dir, testKey())) }.create() as DriverResult.Ok).driver
        val database = AppDatabase(driver)
        database.transaction { database.transaction { database.settingQueries.put("kept", "1") } }
        assertTrue(runCatching { database.transaction { error("undone") } }.isFailure)

        gate.seal()
        val took = measureTime { gate.awaitIdle() }
        assertTrue(took < 500.milliseconds, "$took")
        driver.close()
        NSFileManager.defaultManager.removeItemAtPath(dir, null)
        Unit
    }

    private fun tableCount(driver: NativeSqliteDriver): Long =
        driver
            .executeQuery(
                null,
                "SELECT count(*) FROM sqlite_master",
                { c ->
                    c.next()
                    QueryResult.Value(c.getLong(0)!!)
                },
                0,
            )
            .value
}
