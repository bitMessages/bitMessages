package com.yet1other.bit.database.driver

import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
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

            DATABASE_FILE_SUFFIXES.forEach { assertFalse(File(file.path + it).exists(), "app.db$it") }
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
}
