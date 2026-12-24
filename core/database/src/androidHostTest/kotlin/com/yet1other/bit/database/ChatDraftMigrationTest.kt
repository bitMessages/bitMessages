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
 * 13 -> 14 (`chat_draft`), with foreign keys on, as the app's drivers do. As the newest migration's test it also checks that the
 * migrated file ends as a fresh install, from every schema with Live rows.
 */
class ChatDraftMigrationTest {

    private val before = 13L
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

    private val rowsOfThirteen = listOf(
        "INSERT INTO peer(peer_id, nickname, first_seen, last_seen) VALUES ($peer, 'Alex', 1, 2)",
        "INSERT INTO chat(chat_id, kind, peer_id, last_activity, pinned, touched) VALUES (1, 'PRIVATE', $peer, 30, 1, 1), " +
            "(2, 'SAVED', NULL, 50, 0, 0), (3, 'LIVE', NULL, 60, 0, 0)",
        "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, sort_key, body, status, unread) VALUES " +
            "(X'B1', 1, $peer, 1, 30, 30, 'theirs', 'RECEIVED', 1)",
        "INSERT INTO saved_message(message_id, chat_id, sent_at, sort_key, body) VALUES (X'C1', 2, 40, 40, 'a note')",
        "INSERT INTO live_message(message_id, chat_id, sent_at, sort_key, kind, body, status) VALUES (X'D1', 3, 50, 50, 'TEXT', 'hi', 'SENT')",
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

    /** Every table and row of [tables], and the text of the whole schema but the new table. */
    private fun SqlDriver.all(tables: List<String>): List<String?> = tables.flatMap { table ->
        val columns = columns(table).map { it.substringBefore(' ') }
        rows("SELECT '$table' || ${columns.joinToString(" || ") { "'|' || quote(\"$it\")" }} FROM $table ORDER BY 1")
    } + rows("SELECT sql FROM sqlite_master WHERE sql IS NOT NULL AND name <> 'chat_draft' ORDER BY type, name")

    @Test
    fun nothingElseChanges() {
        var tables = emptyList<String>()
        var old = emptyList<String?>()
        val db = migrate(before, rowsOfThirteen) {
            tables = it.names("table")
            old = it.all(tables)
        }

        assertTrue(old.size > 20 && old.any { it.orEmpty().startsWith("live_message|") }, "the test has something to compare")
        assertEquals(old, db.all(tables))
        assertEquals(tables + "chat_draft", (tables + (db.names("table") - tables.toSet())))
        assertEquals(listOf<String?>("0"), db.rows("SELECT CAST(count(*) AS TEXT) FROM chat_draft"))
        assertEquals(emptyList(), db.rows("PRAGMA foreign_key_check"))
    }

    @Test
    fun theTableRefusesWhatCannotBeAndGoesWithItsChat() {
        val db = migrate(before, rowsOfThirteen)
        fun insert(chat: Int, values: String) =
            db.execute(null, "INSERT INTO chat_draft(chat_id, body, reply_to, written_at, place, place_offset) VALUES ($chat, $values)", 0)

        assertFailsWith<Exception>("no chat") { insert(9, "'a', NULL, 1, NULL, NULL") }
        assertFailsWith<Exception>("no time") { insert(1, "'a', NULL, NULL, NULL, NULL") }
        assertFailsWith<Exception>("a quote alone") { insert(1, "NULL, X'B1', NULL, X'B1', 0") }
        assertFailsWith<Exception>("no offset") { insert(1, "'a', NULL, 1, X'B1', NULL") }
        assertFailsWith<Exception>("nothing") { insert(1, "NULL, NULL, NULL, NULL, NULL") }

        insert(1, "'a', X'B1', 1, NULL, NULL")
        insert(2, "NULL, NULL, NULL, X'C1', 7")
        insert(3, "'', X'D1', 1, X'D1', 0")
        db.execute(null, "DELETE FROM chat WHERE chat_id = 3", 0)
        assertEquals(listOf<String?>("1", "2"), db.rows("SELECT CAST(chat_id AS TEXT) FROM chat_draft ORDER BY chat_id"))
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
}
