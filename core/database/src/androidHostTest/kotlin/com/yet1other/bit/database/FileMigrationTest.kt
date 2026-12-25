package com.yet1other.bit.database

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.File
import java.nio.file.Files
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * 16 -> 17 (files), with foreign keys on, as the app's drivers do. As the newest migration's test it also checks that the
 * migrated file ends as a fresh install, from every schema with Live rows.
 */
class FileMigrationTest {

    private val before = 16L
    private val file: File = Files.createTempFile("schema", ".db").toFile()
    private val schema = AppDatabase.Schema.synchronous()
    private val url get() = "jdbc:sqlite:${file.path}"
    private var migrated: JdbcSqliteDriver? = null

    @AfterTest
    fun tearDown() {
        migrated?.close()
        file.delete()
    }

    /** The one column of [sql]. */
    private fun SqlDriver.rows(sql: String): List<String?> = executeQuery(
        null,
        sql,
        { cursor ->
            val rows = mutableListOf<String?>()
            while (cursor.next().value) rows += cursor.getString(0)
            QueryResult.Value(rows.toList())
        },
        0,
    ).value

    private val peer = "X'0101010101010101'"

    private val rowsOfSixteen = listOf(
        "INSERT INTO peer(peer_id, nickname, first_seen, last_seen) VALUES ($peer, 'Alex', 1, 2)",
        "INSERT INTO chat(chat_id, kind, peer_id, last_activity, touched) VALUES (1, 'PRIVATE', $peer, 30, 1), (2, 'SAVED', NULL, 50, 0)",
        "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, sort_key, body, status, unread) VALUES " +
            "(X'B1', 1, $peer, 1, 30, 30, 'theirs', 'RECEIVED', 1), (X'B2', 1, NULL, 1, 31, 31, 'mine', 'QUEUED', 0)",
        "INSERT INTO saved_message(message_id, chat_id, sent_at, sort_key, body) VALUES (X'C1', 2, 40, 40, 'a note')",
        "INSERT INTO chat_draft(chat_id, body, written_at) VALUES (1, 'unsent', 1)",
        "INSERT INTO media_message(message_id, mime, size, parts, sha256, codec, duration_ms, waveform, state) VALUES " +
            "(X'B2', 'audio/opus', 3, 1, zeroblob(32), 2, 40, X'01', 'COMPLETE')",
        "INSERT INTO media_part(message_id, part_index, part_id, data) VALUES (X'B2', 0, X'B3', X'020102')",
        "INSERT INTO saved_voice(message_id, codec, duration_ms, waveform, data) VALUES (X'C1', 2, 40, X'01', X'020102')",
        "INSERT INTO outbox(message_id, recipient, kind, state, attempts, expires_at, payload) VALUES (X'B3', $peer, 'MEDIA_PART', 'PENDING', 0, 100, X'14')",
        "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, sort_key, body, status) VALUES (X'B4', 1, NULL, 2, 32, 32, 'a photo', 'SENT')",
        "INSERT INTO media_message(message_id, mime, size, parts, sha256, state) VALUES (X'B4', 'image/jpeg', 1, 1, zeroblob(32), 'COMPLETE')",
        "INSERT INTO media_photo(message_id, width, height, blurhash) VALUES (X'B4', 4, 3, 'LEHV6n')",
        "INSERT INTO saved_message(message_id, chat_id, sent_at, sort_key, body) VALUES (X'C2', 2, 41, 41, 'a picture')",
        "INSERT INTO saved_photo(message_id, width, height, blurhash, data) VALUES (X'C2', 4, 3, 'LEHV6n', X'FF')",
    )

    /** The committed schema 1 file at [version] with [statements]; [read] sees it before it is migrated by a driver of its own. */
    private fun migrate(version: Long, statements: List<String>, read: (SqlDriver) -> Unit = {}): JdbcSqliteDriver {
        File("src/commonMain/sqldelight/databases/1.db").copyTo(file, overwrite = true)
        JdbcSqliteDriver(url, Properties()).use { old ->
            schema.migrate(old, 1, version)
            statements.forEach { old.execute(null, it, 0) }
            read(old)
        }
        migrated?.close()
        return JdbcSqliteDriver(url, foreignKeysOn()).also {
            migrated = it
            schema.migrate(it, version, schema.version)
        }
    }

    /** Every row of [tables], a table with its columns. */
    private fun SqlDriver.all(tables: Map<String, List<String>>): List<String?> = tables.flatMap { (table, columns) ->
        rows("SELECT '$table' || ${columns.joinToString(" || ") { "'|' || quote(\"$it\")" }} FROM $table ORDER BY 1")
    }

    @Test
    fun noRowIsLostAndThereAreNoFiles() {
        var tables = emptyMap<String, List<String>>()
        var old = emptyList<String?>()
        val db = migrate(before, rowsOfSixteen) { driver ->
            tables = driver.names("table").associateWith { table -> driver.columns(table).map { it.substringBefore(' ') } }
            old = driver.all(tables)
        }

        assertTrue(old.size >= 12, "the test has something to compare")
        assertEquals(old, db.all(tables))
        assertEquals(
            listOf<String?>("0"),
            db.rows("SELECT CAST((SELECT count(*) FROM file_message) + (SELECT count(*) FROM saved_file) + (SELECT count(*) FROM file_left) AS TEXT)"),
        )
        assertEquals(emptyList(), db.rows("PRAGMA foreign_key_check"))
    }

    @Test
    fun theMigratedFileEndsAsAFreshInstall() {
        val old = listOf("INSERT INTO chat(chat_id, kind, unread, last_activity) VALUES (1, 'LIVE', 0, 40)")
        for (version in 6L until schema.version) assertSameAsFresh(migrate(version, old))
    }

    /** Tables, indexes, triggers, columns in their order, references and CHECKs. */
    private fun assertSameAsFresh(db: SqlDriver) {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { fresh ->
            schema.create(fresh)
            assertEquals(fresh.names("table"), db.names("table"))
            assertEquals(fresh.indexes(), db.indexes())
            assertEquals(fresh.triggers(), db.triggers())
            for (table in fresh.names("table")) {
                assertEquals(fresh.columns(table), db.columns(table), table)
                assertEquals(fresh.references(table), db.references(table), table)
                assertEquals(fresh.checks(table), db.checks(table), "the CHECKs of $table")
            }
        }
    }

    private fun SqlDriver.names(type: String): List<String> =
        rows("SELECT name FROM sqlite_master WHERE type = '$type' AND name NOT LIKE 'sqlite_%' ORDER BY name").filterNotNull()

    private fun SqlDriver.indexes(): List<String> =
        rows("SELECT sql FROM sqlite_master WHERE type = 'index' AND sql IS NOT NULL ORDER BY name").filterNotNull()

    private fun SqlDriver.triggers(): List<String> =
        rows("SELECT sql FROM sqlite_master WHERE type = 'trigger' ORDER BY name").filterNotNull()

    private fun SqlDriver.columns(table: String): List<String> =
        rows("SELECT name || ' ' || type || ' ' || \"notnull\" || ' ' || coalesce(dflt_value, '') || ' ' || pk FROM pragma_table_info('$table') ORDER BY cid")
            .filterNotNull()

    private fun SqlDriver.references(table: String): List<String> =
        rows("SELECT \"from\" || ' ' || \"table\" || ' ' || on_delete FROM pragma_foreign_key_list('$table') ORDER BY id").filterNotNull()

    private fun SqlDriver.checks(table: String): List<String> =
        rows("SELECT sql FROM sqlite_master WHERE type = 'table' AND name = '$table'").single().orEmpty()
            .lines().map { it.trim().removeSuffix(",") }.filter { it.startsWith("CHECK") }

    /** In a migrated file as in a fresh one. */
    private fun both(check: (SqlDriver) -> Unit) = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).use { fresh ->
        schema.create(fresh)
        rowsOfSixteen.forEach { fresh.execute(null, it, 0) }
        for (db in listOf(fresh, migrate(before, rowsOfSixteen))) check(db)
    }

    private fun SqlDriver.file(
        message: String = "X'B1'", name: String = "'a.pdf'", size: Int = 3, hash: String = "zeroblob(32)", key: String = "zeroblob(32)", chunk: Int = 1024,
        state: String = "OFFERED", next: Int = 0, stored: String = "'s1', zeroblob(32)",
    ) = execute(
        null,
        "INSERT INTO file_message(message_id, name, size, sha256, file_key, chunk_size, offer, expires_at, state, next_chunk, stored_name, stored_key) " +
            "VALUES ($message, $name, $size, $hash, $key, $chunk, 1, 9, '$state', $next, $stored)",
        0,
    )

    private fun SqlDriver.savedFile(message: String = "X'C1'", name: String = "'a.pdf'", size: Int = 3, stored: String = "'s2'", key: String = "zeroblob(32)") =
        execute(null, "INSERT INTO saved_file(message_id, name, size, stored_name, stored_key) VALUES ($message, $name, $size, $stored, $key)", 0)

    @Test
    fun aRowThatIsNoWholeFileIsRefused() = both { db ->
        fun refused(what: String, why: String = "CHECK", insert: () -> Any) {
            val e = assertFailsWith<Exception>(what) { insert() }
            assertTrue(why in e.message.orEmpty(), "$what: ${e.message}")
        }
        refused("no name") { db.file(name = "''") }
        refused("empty") { db.file(size = 0) }
        refused("a short hash") { db.file(hash = "zeroblob(31)") }
        refused("a long key") { db.file(key = "zeroblob(33)") }
        refused("no chunk size") { db.file(chunk = 0) }
        refused("an unknown state") { db.file(state = "MOVING") }
        refused("a chunk before the first") { db.file(next = -1) }
        refused("a stored file without its key") { db.file(stored = "'s1', NULL") }
        refused("a key without its file") { db.file(stored = "NULL, zeroblob(32)") }
        refused("a short stored key") { db.file(stored = "'s1', zeroblob(31)") }
        refused("whole, but not here") { db.file(state = "COMPLETE", stored = "NULL, NULL") }
        refused("no message", why = "FOREIGN KEY") { db.file(message = "X'FF'") }
        refused("a Saved row", why = "FOREIGN KEY") { db.file(message = "X'C1'") }
        refused("no name") { db.savedFile(name = "''") }
        refused("empty") { db.savedFile(size = 0) }
        refused("a short key") { db.savedFile(key = "zeroblob(31)") }
        refused("a private message", why = "FOREIGN KEY") { db.savedFile(message = "X'B1'") }
        db.file()
        db.savedFile()
        refused("one stored file for two", why = "UNIQUE") { db.file(message = "X'B2'") }
        refused("one stored file for two", why = "UNIQUE") { db.savedFile(message = "X'C2'") }
    }

    @Test
    fun aRowThatGoesOrLetsGoLeavesTheNameOfItsStoredFile() = both { db ->
        fun left() = db.rows("SELECT stored_name FROM file_left ORDER BY stored_name")
        db.file()
        db.file(message = "X'B2'", stored = "NULL, NULL")
        db.file(message = "X'B4'", stored = "'s4', zeroblob(32)")
        db.savedFile()
        db.execute(null, "UPDATE file_message SET state = 'CANCELLED', stored_name = stored_name WHERE message_id = X'B4'", 0)
        assertEquals(emptyList(), left(), "it still has it")
        db.execute(null, "UPDATE file_message SET stored_name = NULL, stored_key = NULL WHERE message_id = X'B4'", 0)
        assertEquals(listOf<String?>("s4"), left())

        db.execute(null, "DELETE FROM private_message", 0)
        db.execute(null, "DELETE FROM saved_message", 0)

        assertEquals(listOf<String?>("s1", "s2", "s4"), left(), "also by the cascade")
        assertEquals(listOf<String?>("0"), db.rows("SELECT CAST((SELECT count(*) FROM file_message) + (SELECT count(*) FROM saved_file) AS TEXT)"))
    }
}
