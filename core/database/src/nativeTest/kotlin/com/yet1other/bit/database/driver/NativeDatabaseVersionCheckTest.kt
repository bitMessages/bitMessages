package com.yet1other.bit.database.driver

import cnames.structs.sqlite3
import co.touchlab.sqliter.DatabaseFileContext
import co.touchlab.sqliter.sqlite3.SQLITE_OK
import co.touchlab.sqliter.sqlite3.sqlite3_close_v2
import co.touchlab.sqliter.sqlite3.sqlite3_exec
import co.touchlab.sqliter.sqlite3.sqlite3_open
import com.yet1other.bit.database.AppDatabase
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile

/** The native reader against the system SQLite, as the app runs it. */
@OptIn(ExperimentalForeignApi::class)
class NativeDatabaseVersionCheckTest {

    private val files = NSFileManager.defaultManager
    private val dir = NSTemporaryDirectory() + "version-check-" + NSUUID().UUIDString
    private val path = "$dir/$DATABASE_NAME"
    private val supported = AppDatabase.Schema.version

    init {
        files.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
    }

    @AfterTest
    fun tearDown() {
        files.removeItemAtPath(dir, error = null)
    }

    /** A real database file with [version] in its header and one row, in WAL mode like the app's. */
    private fun database(version: Long) = memScoped {
        val db = alloc<CPointerVar<sqlite3>>()
        check(sqlite3_open(path, db.ptr) == SQLITE_OK)
        val sql = "PRAGMA journal_mode = WAL; CREATE TABLE kept(value TEXT); INSERT INTO kept VALUES ('row'); " +
            "PRAGMA user_version = $version;"
        check(sqlite3_exec(db.value, sql, null, null, null) == SQLITE_OK)
        sqlite3_close_v2(db.value)
    }

    private fun bytes(): NSData? = NSData.dataWithContentsOfFile(path)

    @Test
    fun aFileFromANewerBuildIsReportedAndLeftByteForByte() {
        database(supported + 1)
        val before = assertNotNull(bytes())

        val check = readStoredVersion(path).check()

        assertEquals(DatabaseVersionCheck.NewerThanApp(stored = supported + 1, supported = supported), check)
        // NSData equality is isEqual: on the contents.
        assertEquals(before, bytes(), "The file must be byte for byte the same")
    }

    @Test
    fun theSameSchemaOpensAsBefore() {
        database(supported)

        assertEquals(StoredVersion.Found(supported), readStoredVersion(path))
        assertEquals(DatabaseVersionCheck.CanOpen, readStoredVersion(path).check())
    }

    @Test
    fun anOlderSchemaIsLeftForTheDriverToMigrate() {
        database(supported - 1)
        val before = assertNotNull(bytes())

        assertEquals(StoredVersion.Found(supported - 1), readStoredVersion(path))
        assertEquals(DatabaseVersionCheck.CanOpen, readStoredVersion(path).check())
        // NSData equality is isEqual: on the contents.
        assertEquals(before, bytes(), "The file must be byte for byte the same")
    }

    @Test
    fun aFirstLaunchCreatesNoFile() {
        assertEquals(StoredVersion.Missing, readStoredVersion(path))
        assertFalse(files.fileExistsAtPath(path))
    }

    @Test
    fun aFileSqliteCannotReadIsNotCalledNewer() {
        NSString.create(string = "not a database, ".repeat(64)).writeToFile(path, true, NSUTF8StringEncoding, null)
        val before = assertNotNull(bytes())

        assertEquals(StoredVersion.Unreadable, readStoredVersion(path))
        // NSData equality is isEqual: on the contents.
        assertEquals(before, bytes(), "The file must be byte for byte the same")
    }

    @Test
    fun theCheckReadsTheFileTheDriverOpens() {
        assertEquals(DatabaseFileContext.databasePath(DATABASE_NAME, null), nativeDatabasePath())
    }
}
