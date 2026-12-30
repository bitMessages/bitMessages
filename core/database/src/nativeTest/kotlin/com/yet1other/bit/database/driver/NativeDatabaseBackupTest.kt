package com.yet1other.bit.database.driver

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDomainMask

/**
 * ADR-007: the folder of the database carries the "exclude from backups" mark. The simulator shows that the mark is set
 * and stays; that a real iCloud or computer backup leaves the folder out is seen on a phone only.
 */
@OptIn(ExperimentalForeignApi::class)
class NativeDatabaseBackupTest {

    private val files = NSFileManager.defaultManager

    // Application Support, as in the app: the system leaves the temporary folder out of backups by itself.
    private val folder =
        (NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String) +
            "/backup-test-" +
            NSUUID().UUIDString
    private val path = "$folder/$DATABASE_NAME"

    @AfterTest
    fun tearDown() {
        files.removeItemAtPath(folder, error = null)
    }

    @Test
    fun the_folder_is_made_and_marked_with_the_first_database() {
        open().apply { insertChat() }.close()

        assertTrue(files.fileExistsAtPath(path))
        assertTrue(marked())
    }

    @Test
    fun a_database_of_an_older_build_is_marked_at_the_next_launch_and_keeps_its_rows() {
        files.createDirectoryAtPath(folder, true, null, null)
        nativeDriver(folder, testKey()).apply { insertChat() }.close()
        assertFalse(marked(), "an older build left no mark")

        val driver = open()

        assertTrue(marked())
        assertTrue(driver.hasChat())
        driver.close()
    }

    @Test
    fun the_side_files_are_inside_the_marked_folder() {
        val driver = open()
        driver.insertChat()

        assertTrue(files.fileExistsAtPath("$path-wal"))
        assertTrue(files.fileExistsAtPath("$path-shm"))
        assertTrue(marked())
        driver.close()
    }

    @Test
    fun the_mark_stays_after_a_wipe_and_covers_the_new_database() {
        open().apply { insertChat() }.close()

        deleteDatabaseFiles(path)
        assertTrue(marked(), "the wipe removes the files, not the folder")
        val fresh = open()

        assertFalse(fresh.hasChat())
        assertTrue(files.fileExistsAtPath(path))
        assertTrue(marked())
        fresh.close()
    }

    private fun open(): SqlDriver = assertIs<DriverResult.Ok>(openNativeDatabase(folder, testKey())).driver

    /** A URL of its own for each read: a URL keeps the values it read before. */
    private fun marked(): Boolean {
        val values =
            NSURL.fileURLWithPath(folder, isDirectory = true)
                .resourceValuesForKeys(listOf(NSURLIsExcludedFromBackupKey), error = null)
        return when (val value = values?.get(NSURLIsExcludedFromBackupKey)) {
            is Boolean -> value
            is NSNumber -> value.boolValue
            else -> false
        }
    }

    private fun SqlDriver.insertChat() {
        execute(null, "INSERT INTO chat(kind, last_activity) VALUES ('SAVED', 1)", 0)
    }

    private fun SqlDriver.hasChat(): Boolean =
        executeQuery(
                null,
                "SELECT count(*) FROM chat",
                { cursor ->
                    cursor.next()
                    QueryResult.Value(cursor.getLong(0) == 1L)
                },
                0,
            )
            .value
}
