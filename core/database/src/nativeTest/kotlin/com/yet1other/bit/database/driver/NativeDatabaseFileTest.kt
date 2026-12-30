package com.yet1other.bit.database.driver

import cnames.structs.sqlite3
import co.touchlab.sqliter.DatabaseFileContext
import co.touchlab.sqliter.sqlite3.SQLITE_OK
import co.touchlab.sqliter.sqlite3.sqlite3_close_v2
import co.touchlab.sqliter.sqlite3.sqlite3_exec
import co.touchlab.sqliter.sqlite3.sqlite3_open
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
import platform.posix.chmod

/** A database in the clear, as a build from before the encryption left it. */
@OptIn(ExperimentalForeignApi::class) internal fun plaintext(path: String) = database(path, version = 20, key = null)

/** A real file with [version] in its header and one row, in WAL mode like the app's. */
@OptIn(ExperimentalForeignApi::class)
private fun database(path: String, version: Long, key: DatabaseKey?) = memScoped {
    val db = alloc<CPointerVar<sqlite3>>()
    check(sqlite3_open(path, db.ptr) == SQLITE_OK)
    key?.let { unlock(checkNotNull(db.value), it) }
    val sql =
        "PRAGMA journal_mode = WAL; CREATE TABLE kept(value TEXT); INSERT INTO kept VALUES ('row'); PRAGMA user_version = $version;"
    check(sqlite3_exec(db.value, sql, null, null, null) == SQLITE_OK)
    sqlite3_close_v2(db.value)
}

/** What the launch asks the file, with the SQLCipher the app has. */
@OptIn(ExperimentalForeignApi::class)
class NativeDatabaseFileTest {
    private val files = NSFileManager.defaultManager
    private val dir = NSTemporaryDirectory() + "database-file-" + NSUUID().UUIDString
    private val path = "$dir/$DATABASE_NAME"
    private val file = FileOnDisk(path)

    init {
        files.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
    }

    @AfterTest
    fun tearDown() {
        files.removeItemAtPath(dir, error = null)
    }

    private fun bytes(): NSData? = NSData.dataWithContentsOfFile(path)

    @Test
    fun theVersionIsReadWithTheKeyAndTheFileStaysByteForByte() {
        database(path, version = 7, testKey())
        val before = assertNotNull(bytes())

        assertEquals(DatabaseHeader.ENCRYPTED, file.header())
        assertEquals(StoredVersion.Found(7), file.version(testKey()))
        // NSData equality is isEqual: on the contents.
        assertEquals(before, bytes())
    }

    /** The version of a database that was not closed is in its WAL only. */
    @Test
    fun theVersionOfAnOpenDatabaseIsReadToo() {
        val driver = nativeDriver(dir, testKey())
        driver.execute(null, "INSERT INTO setting(key, value) VALUES ('a', 'b')", 0)
        driver.execute(null, "PRAGMA user_version = 99", 0)

        assertEquals(StoredVersion.Found(99), file.version(testKey()))
        driver.close()
    }

    @Test
    fun aWrongKeyAndADamagedFileCannotBeReadAndNoLaterTryHelps() {
        database(path, version = 7, testKey())
        assertEquals(StoredVersion.Unreadable, file.version(testKey(2)))

        write("not a database, ".repeat(512))
        assertEquals(DatabaseHeader.ENCRYPTED, file.header())
        assertEquals(StoredVersion.Unreadable, file.version(testKey()))
    }

    @Test
    fun noFileAndAnEmptyOneHoldNothingAndNoneIsMade() {
        assertEquals(DatabaseHeader.MISSING, file.header())
        assertFalse(files.fileExistsAtPath(path))

        files.createFileAtPath(path, null, null)
        assertEquals(DatabaseHeader.MISSING, file.header())
    }

    @Test
    fun aShortFileIsNotEmpty() {
        write("short")
        assertEquals(DatabaseHeader.ENCRYPTED, file.header())
        assertEquals(StoredVersion.Unreadable, file.version(testKey()))
    }

    /** iOS refuses a protected file the same way, only with another error. */
    @Test
    fun aFileThatIsNotGivenIsRefusedAndNotSaidToBeUnreadable() {
        database(path, version = 7, testKey())
        chmod(path, 0u)

        assertEquals(DatabaseHeader.REFUSED, file.header())
        assertEquals(StoredVersion.Refused, file.version(testKey()))
        chmod(path, 384u)
        assertEquals(StoredVersion.Found(7), file.version(testKey()))
    }

    @Test
    fun theLaunchAsksTheFileTheDriverOpens() {
        assertEquals(DatabaseFileContext.databasePath(DATABASE_NAME, null), nativeDatabasePath())
    }

    private fun write(text: String) {
        NSString.create(string = text).writeToFile(path, true, NSUTF8StringEncoding, null)
    }
}
