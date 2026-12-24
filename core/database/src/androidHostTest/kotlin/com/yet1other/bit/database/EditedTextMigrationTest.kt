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
import kotlin.test.assertTrue

/**
 * 14 -> 15 (edited texts), with foreign keys on, as the app's drivers do. As the newest migration's test it also checks that the
 * migrated file ends as a fresh install, from every schema with Live rows.
 */
class EditedTextMigrationTest {

    private val before = 14L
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

    private fun entry(id: Int, kind: String, state: String, attempts: Int, payload: String = "NULL") =
        "INSERT INTO outbox(message_id, recipient, kind, state, attempts, expires_at, payload) VALUES " +
            "(X'${id.toString(16)}', $peer, '$kind', '$state', $attempts, 100, $payload)"

    private val rowsOfFourteen = listOf(
        "INSERT INTO peer(peer_id, nickname, first_seen, last_seen) VALUES ($peer, 'Alex', 1, 2)",
        "INSERT INTO chat(chat_id, kind, peer_id, last_activity, touched) VALUES (1, 'PRIVATE', $peer, 30, 1), (2, 'SAVED', NULL, 50, 0)",
        "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, sort_key, body, status, unread) VALUES " +
            "(X'B1', 1, $peer, 1, 30, 30, 'theirs', 'RECEIVED', 1), (X'B2', 1, NULL, 1, 31, 31, 'mine', 'QUEUED', 0)",
        "INSERT INTO saved_message(message_id, chat_id, sent_at, sort_key, body) VALUES (X'C1', 2, 40, 40, 'a note')",
        "INSERT INTO chat_draft(chat_id, body, written_at) VALUES (1, 'unsent', 1)",
        entry(0xB2, "PRIVATE_TEXT", "PENDING", 0),
        entry(0xB3, "PRIVATE_TEXT", "EXPIRED", 0),
        entry(0xB4, "PRIVATE_TEXT", "IN_FLIGHT", 3),
        entry(0xB5, "REACTION", "PENDING", 0, "X'04'"),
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
    fun noRowIsLostAndNothingCountsAsEdited() {
        var tables = emptyMap<String, List<String>>()
        var old = emptyList<String?>()
        val db = migrate(before, rowsOfFourteen) { driver ->
            tables = (driver.names("table") - "outbox").associateWith { table -> driver.columns(table).map { it.substringBefore(' ') } }
            old = driver.all(tables)
        }

        assertTrue(old.size >= 7, "the test has something to compare")
        assertEquals(old, db.all(tables))
        assertEquals(
            listOf<String?>("0"),
            db.rows(
                "SELECT CAST((SELECT count(*) FROM private_message WHERE edited_at IS NOT NULL OR edit_version IS NOT NULL OR edit_event IS NOT NULL) " +
                    "+ (SELECT count(*) FROM saved_message WHERE edited_at IS NOT NULL) AS TEXT)",
            ),
        )
        assertEquals(emptyList(), db.rows("PRAGMA foreign_key_check"))
    }

    /** An older build counted an attempt after the send, so its 0 proves nothing. */
    @Test
    fun noTextOfAnOlderBuildCountsAsNeverTried() {
        val db = migrate(before, rowsOfFourteen)
        assertEquals(
            listOf<String?>("B2|PENDING|1", "B3|EXPIRED|1", "B4|IN_FLIGHT|3", "B5|PENDING|0"),
            db.rows("SELECT hex(message_id) || '|' || state || '|' || attempts FROM outbox ORDER BY message_id"),
        )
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
