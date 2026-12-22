package com.yet1other.bit.database.driver

import com.yet1other.bit.database.saved.EraseSavedOnWipe
import com.yet1other.bit.database.saved.SavedToKeep
import kotlinx.cinterop.ExperimentalForeignApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.writeToFile

/** The emergency wipe's database step with the posix calls the app uses on iOS. */
@OptIn(ExperimentalForeignApi::class)
class NativeDatabaseFilesTest {

    @Test
    fun deletes_the_database_and_its_side_files_and_succeeds_when_they_are_gone() {
        val dir = NSTemporaryDirectory() + NSUUID().UUIDString
        val files = NSFileManager.defaultManager
        files.createDirectoryAtPath(dir, true, null, null)
        val path = "$dir/$DATABASE_NAME"
        (DATABASE_SIDE_FILE_SUFFIXES + "").forEach { files.createFileAtPath(path + it, null, null) }

        deleteDatabaseFiles(path)
        deleteDatabaseFiles(path)

        (DATABASE_SIDE_FILE_SUFFIXES + "").forEach { assertFalse(files.fileExistsAtPath(path + it), "app.db$it") }
        files.removeItemAtPath(dir, null)
    }

    @Test
    fun the_side_files_stay_while_the_database_itself_cannot_be_deleted() = inFolder { path ->
        // unlink refuses a folder, as it would a locked file.
        files.createDirectoryAtPath(path, true, null, null)
        files.createFileAtPath("$path-wal", null, null)

        assertFailsWith<IllegalStateException> { deleteDatabaseFiles(path) }

        assertTrue(files.fileExistsAtPath("$path-wal"))
        assertTrue(databaseExists(path))
    }

    @Test
    fun a_crash_after_the_database_went_is_finished() = inFolder { path ->
        DATABASE_SIDE_FILE_SUFFIXES.forEach { files.createFileAtPath(path + it, null, null) }
        assertFalse(databaseExists(path))

        deleteDatabaseFiles(path)

        DATABASE_SIDE_FILE_SUFFIXES.forEach { assertFalse(files.fileExistsAtPath(path + it), "app.db$it") }
    }

    @Test
    fun the_wipes_own_connection_reads_what_the_open_database_has_only_in_its_wal() = inFolder { path ->
        val driver = nativeDriver(path.substringBeforeLast('/'))
        driver.execute(null, "INSERT INTO chat(kind, peer_id, unread, last_activity) VALUES ('SAVED', NULL, 0, 1)", 0)
        driver.execute(
            null,
            "INSERT INTO message(message_id, chat_id, sender, sender_seq, sent_at, sort_key, kind, body, status, sender_name) " +
                "SELECT X'01', chat_id, NULL, 0, 1, 1, 'TEXT', 'Привет 👋', 'SAVED', '3F2A' FROM chat " +
                "UNION ALL SELECT X'02', chat_id, NULL, 0, 2, 2, 'TEXT', 'mine', 'SAVED', NULL FROM chat",
            0,
        )
        assertNull(readSavedToKeep(path), "no choice: erase")
        driver.execute(null, "INSERT INTO setting(key, value) VALUES ('${EraseSavedOnWipe.KEY}', '${EraseSavedOnWipe.OFF}')", 0)

        assertEquals(listOf(SavedToKeep("Привет 👋", "3F2A"), SavedToKeep("mine", null)), readSavedToKeep(path))
        driver.close()
    }

    @Test
    fun a_row_that_names_a_missing_row_is_refused() = inFolder { path ->
        val driver = nativeDriver(path.substringBeforeLast('/'))
        val refused = assertFails {
            driver.execute(null, "INSERT INTO chat(kind, peer_id, unread, last_activity) VALUES ('PRIVATE', X'01', 0, 1)", 0)
        }
        assertTrue("FOREIGN KEY" in refused.message.orEmpty(), refused.message)
        driver.close()
    }

    @Test
    fun a_file_that_is_no_database_is_an_error_and_a_missing_one_is_not_created() = inFolder { path ->
        assertFailsWith<IllegalStateException> { readSavedToKeep(path) }
        assertFalse(files.fileExistsAtPath(path))

        NSString.create(string = "not a database, ".repeat(64)).writeToFile(path, true, NSUTF8StringEncoding, null)
        assertFailsWith<IllegalStateException> { readSavedToKeep(path) }
    }

    private val files = NSFileManager.defaultManager

    private fun inFolder(test: (path: String) -> Unit) {
        val dir = NSTemporaryDirectory() + NSUUID().UUIDString
        files.createDirectoryAtPath(dir, true, null, null)
        try {
            test("$dir/$DATABASE_NAME")
        } finally {
            files.removeItemAtPath(dir, null)
        }
    }
}
