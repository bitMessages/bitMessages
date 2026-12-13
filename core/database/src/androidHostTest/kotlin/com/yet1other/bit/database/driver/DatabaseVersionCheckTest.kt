package com.yet1other.bit.database.driver

import com.yet1other.bit.database.AppDatabase
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.fail

/**
 * The Android side of package A on the host: the Android reader itself needs the framework, so here a read-only JDBC
 * connection stands in for it. The native reader is tested with the real system SQLite in nativeTest.
 */
class DatabaseVersionCheckTest {

    private val dir: File = Files.createTempDirectory("version-check").toFile()
    private val file = File(dir, DATABASE_NAME)
    private val supported = AppDatabase.Schema.version

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    /** A real database file with [version] in its header and one row, in WAL mode like the app's. */
    private fun database(version: Long) {
        DriverManager.getConnection("jdbc:sqlite:${file.path}").use { connection ->
            connection.createStatement().use { statement ->
                statement.execute("PRAGMA journal_mode = WAL")
                statement.execute("CREATE TABLE kept(value TEXT)")
                statement.execute("INSERT INTO kept VALUES ('row')")
                statement.execute("PRAGMA user_version = $version")
            }
        }
    }

    private fun readOnlyUserVersion(path: String): Long {
        // sqlite-jdbc's open_mode flags: 1 is SQLITE_OPEN_READONLY, without CREATE.
        val properties = Properties().apply { setProperty("open_mode", "1") }
        return DriverManager.getConnection("jdbc:sqlite:$path", properties).use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery("PRAGMA user_version").use { result ->
                    result.next()
                    result.getLong(1)
                }
            }
        }
    }

    private fun stored() = readStoredVersion(file, ::readOnlyUserVersion)

    @Test
    fun aFileFromANewerBuildIsReportedAndLeftByteForByte() {
        database(supported + 1)
        val before = file.readBytes()

        val check = stored().check()

        assertEquals(DatabaseVersionCheck.NewerThanApp(stored = supported + 1, supported = supported), check)
        assertContentEquals(before, file.readBytes())
    }

    @Test
    fun theSameSchemaOpensAsBefore() {
        database(supported)

        assertEquals(StoredVersion.Found(supported), stored())
        assertEquals(DatabaseVersionCheck.CanOpen, stored().check())
    }

    @Test
    fun anOlderSchemaIsLeftForTheDriverToMigrate() {
        database(supported - 1)
        val before = file.readBytes()

        assertEquals(DatabaseVersionCheck.CanOpen, stored().check())
        // The check only read: the file is still the old version, so the driver's migration runs as before.
        assertContentEquals(before, file.readBytes())
        assertEquals(supported - 1, readOnlyUserVersion(file.path))
    }

    @Test
    fun aFirstLaunchCreatesNoFile() {
        val check = readStoredVersion(file) { fail("a missing file must not be opened") }

        assertEquals(StoredVersion.Missing, check)
        assertEquals(DatabaseVersionCheck.CanOpen, check.check())
        assertFalse(file.exists())
    }

    @Test
    fun aFileSqliteCannotReadIsNotCalledNewer() {
        file.writeText("not a database, ".repeat(64))
        val before = file.readBytes()

        val check = stored()

        assertEquals(StoredVersion.Unreadable, check)
        assertEquals(DatabaseVersionCheck.CanOpen, check.check())
        assertContentEquals(before, file.readBytes())
    }

    @Test
    fun aFolderAtThePathIsNotADatabase() {
        file.mkdirs()

        assertEquals(StoredVersion.Missing, readStoredVersion(file) { fail("a folder must not be opened") })
    }
}
