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
 * 15 -> 16 (photos), with foreign keys on, as the app's drivers do. As the newest migration's test it also checks that the
 * migrated file ends as a fresh install, from every schema with Live rows.
 */
class PhotoMigrationTest {

    private val before = 15L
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

    private val rowsOfFifteen = listOf(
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
    fun noRowIsLostAndAVoiceNoteIsNoPhoto() {
        var tables = emptyMap<String, List<String>>()
        var old = emptyList<String?>()
        val db = migrate(before, rowsOfFifteen) { driver ->
            tables = driver.names("table").associateWith { table -> driver.columns(table).map { it.substringBefore(' ') } }
            old = driver.all(tables)
        }

        assertTrue(old.size >= 7, "the test has something to compare")
        assertEquals(old, db.all(tables))
        assertEquals(
            listOf<String?>("0"),
            db.rows("SELECT CAST(count(*) AS TEXT) FROM media_photo"),
        )
        assertEquals(emptyList(), db.rows("PRAGMA foreign_key_check"))
    }

    @Test
    fun theMigratedFileEndsAsAFreshInstall() {
        val old = listOf("INSERT INTO chat(chat_id, kind, unread, last_activity) VALUES (1, 'LIVE', 0, 40)")
        for (version in 6L until schema.version) assertSameAsFresh(migrate(version, old))
    }

    /** Tables, indexes, columns in their order, references and CHECKs. */
    private fun assertSameAsFresh(db: SqlDriver) {
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { fresh ->
            schema.create(fresh)
            assertEquals(fresh.names("table"), db.names("table"))
            assertEquals(fresh.indexes(), db.indexes())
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

    private fun SqlDriver.columns(table: String): List<String> =
        rows("SELECT name || ' ' || type || ' ' || \"notnull\" || ' ' || coalesce(dflt_value, '') || ' ' || pk FROM pragma_table_info('$table') ORDER BY cid")
            .filterNotNull()

    private fun SqlDriver.references(table: String): List<String> =
        rows("SELECT \"from\" || ' ' || \"table\" || ' ' || on_delete FROM pragma_foreign_key_list('$table') ORDER BY id").filterNotNull()

    private fun SqlDriver.checks(table: String): List<String> =
        rows("SELECT sql FROM sqlite_master WHERE type = 'table' AND name = '$table'").single().orEmpty()
            .lines().map { it.trim().removeSuffix(",") }.filter { it.startsWith("CHECK") }

    @Test
    fun aRowThatIsNoWholePhotoIsRefusedInAMigratedFileAsInAFreshOne() {
        val rows = rowsOfFifteen
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).use { fresh ->
            schema.create(fresh)
            rows.forEach { fresh.execute(null, it, 0) }
            for (db in listOf(fresh, migrate(before, rows))) refusals(db)
        }
    }

    private fun refusals(db: SqlDriver) {
        fun photo(values: String) = db.execute(
            null, "INSERT INTO media_photo(message_id, width, height, blurhash, album_id, album_index, album_count) VALUES (X'B2', $values)", 0,
        )
        fun saved(values: String) = db.execute(
            null, "INSERT INTO saved_photo(message_id, width, height, blurhash, album_id, album_index, album_count, data) VALUES (X'C1', $values)", 0,
        )
        fun refused(values: String, insert: (String) -> Any) {
            val e = assertFailsWith<Exception>(values) { insert(values) }
            assertTrue("CHECK" in e.message.orEmpty(), "$values: ${e.message}")
        }
        val places = listOf("NULL, 0, 1", "1, NULL, 1", "1, 0, NULL", "1, 1, 1", "1, -1, 2", "1, 0, 0", "1, 0, 11")
        for (bad in places.map { "1, 1, 'h', $it" } + listOf("0, 1, 'h', NULL, NULL, NULL", "1, 4097, 'h', NULL, NULL, NULL")) {
            refused(bad, ::photo)
            refused("$bad, X'FF'", ::saved)
        }
        for (bad in listOf("X''", "zeroblob(131073)")) refused("1, 1, 'h', NULL, NULL, NULL, $bad", ::saved)
        photo("4096, 1, 'h', -1, 9, 10")
        saved("4096, 1, 'h', NULL, NULL, NULL, zeroblob(131072)")
        db.execute(null, "DELETE FROM saved_message", 0)
        assertEquals(listOf<String?>("0"), db.rows("SELECT CAST(count(*) AS TEXT) FROM saved_photo"), "the photo goes with its row")
        db.execute(null, "DELETE FROM private_message", 0)
        assertEquals(listOf<String?>("0"), db.rows("SELECT CAST(count(*) AS TEXT) FROM media_photo"))
    }
}
