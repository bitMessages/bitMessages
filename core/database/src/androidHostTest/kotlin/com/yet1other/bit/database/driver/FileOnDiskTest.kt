package com.yet1other.bit.database.driver

import com.yet1other.bit.database.AppDatabase
import net.zetetic.database.sqlcipher.SQLiteNotADatabaseException
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import java.sql.SQLException
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/**
 * What the launch asks the file on Android. SQLCipher's library runs on a phone only (check-minified.sh), so here a read-only JDBC connection to
 * a database in the clear stands in for it; nativeTest has the real one.
 */
class FileOnDiskTest {

    private val dir: File = Files.createTempDirectory("file-on-disk").toFile()
    private val file = File(dir, DATABASE_NAME)
    private val key = DatabaseKey(ByteArray(DatabaseKey.SIZE))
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

    private fun onDisk(read: (String) -> Long = ::readOnlyUserVersion) = FileOnDisk(file) { path, _ -> read(path) }

    @Test
    fun theVersionIsReadAndTheFileStaysByteForByte() {
        database(supported + 1)
        val before = file.readBytes()

        assertEquals(StoredVersion.Found(supported + 1), onDisk().version(key))
        assertContentEquals(before, file.readBytes())
    }

    @Test
    fun onlyANewerSchemaIsNotOpened() {
        assertEquals(DatabaseVersionCheck.NewerThanApp(stored = supported + 1, supported = supported), checkVersion(supported + 1))
        assertEquals(DatabaseVersionCheck.CanOpen, checkVersion(supported))
        assertEquals(DatabaseVersionCheck.CanOpen, checkVersion(supported - 1), "the driver migrates it")
    }

    @Test
    fun theHeaderTellsADatabaseInTheClearFromAnEncryptedOne() {
        assertEquals(DatabaseHeader.MISSING, onDisk().header())
        assertFalse(file.exists(), "asking makes no file")

        file.writeBytes(ByteArray(0))
        assertEquals(DatabaseHeader.MISSING, onDisk().header(), "stopped before the first write")

        database(1)
        assertEquals(DatabaseHeader.PLAINTEXT, onDisk().header())

        file.writeBytes(ByteArray(4096) { (it * 31).toByte() })
        assertEquals(DatabaseHeader.ENCRYPTED, onDisk().header())
        file.writeText("SQLite format 3")
        assertEquals(DatabaseHeader.ENCRYPTED, onDisk().header(), "one byte short")
    }

    @Test
    fun aFileThatIsNotGivenIsRefused() {
        file.mkdirs()

        assertEquals(DatabaseHeader.REFUSED, onDisk().header())
    }

    @Test
    fun anErrorThatMayPassIsNotAFileThatCannotBeRead() {
        fun answer(error: Exception) = onDisk { throw error }.version(key)

        assertEquals(StoredVersion.Unreadable, answer(SQLiteNotADatabaseException("file is not a database (code 26)")))
        assertEquals(StoredVersion.Unreadable, answer(SQLException("[SQLITE_CORRUPT] The database disk image is malformed")))
        for (passing in listOf("SQLITE_IOERR_READ", "SQLITE_BUSY", "SQLITE_CANTOPEN", "SQLITE_NOMEM")) {
            assertEquals(StoredVersion.Refused, answer(SQLException("[$passing] not now")), passing)
        }
        // Stopped in the middle of its first writes: only a connection that may write can take them back.
        assertEquals(StoredVersion.LeftToDriver, answer(SQLException("[SQLITE_READONLY_ROLLBACK] a journal is left")))
        assertFailsWith<IllegalStateException>("a build without the cipher") { answer(IllegalStateException()) }
    }
}
