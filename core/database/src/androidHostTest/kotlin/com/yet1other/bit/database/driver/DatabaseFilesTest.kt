package com.yet1other.bit.database.driver

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The emergency wipe's database step on the host, with a real WAL database that is still open while it is deleted. */
class DatabaseFilesTest {

    private val dir: File = Files.createTempDirectory("wipe-db").toFile()
    private val file = File(dir, DATABASE_NAME)

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun deletes_the_database_and_its_side_files_while_a_connection_is_open() {
        DriverManager.getConnection("jdbc:sqlite:${file.path}").use { open ->
            open.createStatement().use {
                it.execute("PRAGMA journal_mode = WAL")
                it.execute("CREATE TABLE message(text TEXT)")
                it.execute("INSERT INTO message VALUES ('secret')")
            }
            File(file.path + "-journal").writeText("leftover")
            assertTrue(File(file.path + "-wal").exists())

            deleteDatabaseFiles(file)

            (DATABASE_SIDE_FILE_SUFFIXES + "").forEach { assertFalse(File(file.path + it).exists(), "app.db$it") }
            // What still runs keeps a working connection: no crash before the restart.
            open.createStatement().use { it.execute("INSERT INTO message VALUES ('late')") }
        }
        assertFalse(file.exists())

        // The next start opens an empty database at the same path.
        DriverManager.getConnection("jdbc:sqlite:${file.path}").use { fresh ->
            fresh.createStatement().use { statement ->
                statement.executeQuery("SELECT count(*) FROM sqlite_master").use {
                    it.next()
                    assertEquals(0, it.getInt(1))
                }
            }
        }
    }

    @Test
    fun deleting_a_database_that_is_not_there_succeeds() {
        deleteDatabaseFiles(file)
        deleteDatabaseFiles(file)
        assertFalse(file.exists())
    }

    @Test
    fun the_side_files_stay_while_the_database_itself_cannot_be_deleted() {
        // A folder with something in it refuses the delete, as a locked file would.
        File(file, "inside").mkdirs()
        val wal = File(file.path + "-wal").also { it.writeText("newest choice") }

        assertFailsWith<IOException> { deleteDatabaseFiles(file) }

        assertTrue(wal.exists())
    }

    @Test
    fun a_crash_after_the_database_went_is_finished_and_a_new_database_gets_nothing_of_the_old_wal() {
        val saved = File(dir, "wal")
        DriverManager.getConnection("jdbc:sqlite:${file.path}").use { open ->
            open.createStatement().use {
                it.execute("PRAGMA journal_mode = WAL")
                it.execute("CREATE TABLE message(text TEXT)")
            }
            File(file.path + "-wal").copyTo(saved)
        }
        file.delete()
        saved.copyTo(File(file.path + "-wal"), overwrite = true)

        deleteDatabaseFiles(file)

        DATABASE_SIDE_FILE_SUFFIXES.forEach { assertFalse(File(file.path + it).exists(), "app.db$it") }
        DriverManager.getConnection("jdbc:sqlite:${file.path}").use { fresh ->
            fresh.createStatement().use { statement ->
                statement.executeQuery("SELECT count(*) FROM sqlite_master").use {
                    it.next()
                    assertEquals(0, it.getInt(1))
                }
            }
        }
    }
}
