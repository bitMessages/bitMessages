package com.yet1other.bit.database.driver

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.yet1other.bit.database.AppDatabase
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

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
        val old = (gate.wrap { DriverResult.Ok(driver(dir)) }.create(null) as DriverResult.Ok).driver
        old.executeQuery(null, "SELECT count(*) FROM sqlite_master", { c -> c.next(); QueryResult.Value(c.getLong(0)) }, 0)

        gate.seal()
        deleteDatabaseFiles("$dir/$DATABASE_NAME")
        val fresh = driver(dir)
        val before = tableCount(fresh)

        assertFailsWith<CancellationException> { old.execute(null, "CREATE TABLE leaked(x INTEGER)", 0) }
        assertEquals(before, tableCount(fresh))
        fresh.close()
        NSFileManager.defaultManager.removeItemAtPath(dir, null)
    }

    /** The app's driver (as in [nativeDatabaseDriverFactory]), in a folder of the test's own. */
    private fun driver(dir: String) = NativeSqliteDriver(
        schema = AppDatabase.Schema.synchronous(),
        name = DATABASE_NAME,
        onConfiguration = { it.copy(extendedConfig = it.extendedConfig.copy(basePath = dir)) },
    )

    private fun tableCount(driver: NativeSqliteDriver): Long =
        driver.executeQuery(null, "SELECT count(*) FROM sqlite_master", { c -> c.next(); QueryResult.Value(c.getLong(0)!!) }, 0).value
}
