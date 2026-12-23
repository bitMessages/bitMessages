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

/**
 * 10 -> 11 (ADR-055 §7.6: `chat.touched`), with foreign keys on, as the app's drivers do. As the newest migration's test it also
 * checks that the migrated file ends as a fresh install, from every schema with Live rows.
 */
class ChatTouchedMigrationTest {

    /** The schema before `chat.touched`: the only number to change here when the migration gets another one. */
    private val before = 10L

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

    /** The committed schema 1 file at [version] with [statements], then migrated to the newest by a driver of its own. */
    private fun migrate(version: Long, statements: List<String>): JdbcSqliteDriver {
        File("src/commonMain/sqldelight/databases/1.db").copyTo(file, overwrite = true)
        JdbcSqliteDriver(url, Properties()).use { old ->
            schema.migrate(old, 1, version)
            statements.forEach { old.execute(null, it, 0) }
        }
        migrated?.close()
        return JdbcSqliteDriver(url, foreignKeysOn()).also {
            migrated = it
            assertEquals(listOf<String?>("1"), it.rows("PRAGMA foreign_keys"), "the migration runs with foreign keys on")
            schema.migrate(it, version, schema.version)
        }
    }

    /** Chat [n] with peer [n], both from a session; [set] changes columns of the chat. */
    private fun chat(n: Int, set: String? = null) = listOfNotNull(
        "INSERT INTO peer(peer_id, nickname, first_seen, last_seen) VALUES (${peer(n)}, 'P$n', 1, 2)",
        "INSERT INTO chat(chat_id, kind, peer_id, unread, last_activity) VALUES ($n, 'PRIVATE', ${peer(n)}, 0, 1)",
        set?.let { "UPDATE chat SET $it WHERE chat_id = $n" },
    )

    private fun peer(n: Int) = "X'${n.toString().padStart(16, '0')}'"

    private val people = chat(1) + chat(2, "pinned = 1") + chat(3, "archived = 1") + chat(4, "muted = 1") + chat(5, "user_wrote = 1") +
        chat(6) + chat(7) + chat(8, "read_up_to = X'01'") + chat(9, "unread = 1") + chat(10) + chat(13, "last_activity = 0") + chat(14, "last_activity = 30") +
        listOf(
            "INSERT INTO chat(chat_id, kind, peer_id, unread, last_activity) VALUES (11, 'LIVE', NULL, 0, 40), (12, 'SAVED', NULL, 0, 50)",
        )
    private val messages = listOf(
        "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, body, status) VALUES " +
            "(X'B1000000000000000000000000000000', 6, ${peer(6)}, 1, 30, 31, 30, 'theirs', 'RECEIVED')",
        "INSERT INTO deleted_message(message_id, sender, deleted_at) VALUES (X'B2000000000000000000000000000000', ${peer(7)}, 5)",
    )

    /**
     * ADR-055 §7.6: only a private chat without any trace of the user or of a message can go. In 13 the user opened it from the Live area, in 14
     * the messages were cleared long ago: only the time is left of them.
     */
    @Test
    fun onlyAnOldChatThatNothingHappenedInIsUntouched() {
        val db = migrate(before, people + messages)

        assertEquals(listOf<String?>("1", "10"), db.rows("SELECT chat_id FROM chat WHERE touched = 0 ORDER BY chat_id"))
        assertEquals(14, db.rows("SELECT chat_id FROM chat").size)
        assertEquals(listOf<String?>("P1|2"), db.rows("SELECT nickname || '|' || last_seen FROM peer WHERE peer_id = ${peer(1)}"), "what the app shows stays true")
        assertEquals(listOf<String?>("theirs"), db.rows("SELECT body FROM private_message"))
        assertEquals(emptyList(), db.rows("PRAGMA foreign_key_check"))
    }

    /** The media tables of schema 10 hang on a message, so a chat with a voice note has one. */
    @Test
    fun anOldChatWithAVoiceNoteIsTouched() {
        val note = "X'B3000000000000000000000000000000'"
        val db = migrate(
            before,
            chat(1) + chat(2) + listOf(
                "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, body, status) VALUES ($note, 2, ${peer(2)}, 1, 30, 31, 30, '', 'RECEIVED')",
                "INSERT INTO media_message(message_id, mime, size, parts, sha256, codec, duration_ms, waveform, state) VALUES ($note, 'audio/opus', 9000, 2, X'${"AB".repeat(32)}', 2, 1000, X'01', 'RECEIVING')",
                "INSERT INTO media_part(message_id, part_index, part_id, data) VALUES ($note, 0, X'D1000000000000000000000000000000', X'00')",
            ),
        )

        assertEquals(listOf<String?>("1"), db.rows("SELECT chat_id FROM chat WHERE touched = 0"))
        assertEquals(listOf<String?>("RECEIVING"), db.rows("SELECT state FROM media_message"))
        assertEquals(listOf<String?>("1"), db.rows("SELECT CAST(count(*) AS TEXT) FROM media_part"))
    }

    /** What both test phones do: from schema 9 over the voice notes to the newest, in one start. */
    @Test
    fun aFileOfSchemaNineKeepsEverythingUpToTheNewest() {
        val peers = "SELECT hex(peer_id) || '|' || nickname || '|' || first_seen || '|' || last_seen FROM peer ORDER BY peer_id"
        val chats = "SELECT chat_id || kind || coalesce(hex(peer_id), '-') || '|' || unread || '|' || last_activity || '|' || coalesce(hex(read_up_to), '-') || '|' || " +
            "read_owed || user_wrote || pinned || archived || muted FROM chat ORDER BY chat_id"
        val texts = "SELECT hex(message_id) || '|' || chat_id || '|' || coalesce(hex(sender), 'me') || '|' || sort_key || '|' || body || '|' || status FROM private_message ORDER BY rowid"
        val own = "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, body, status) VALUES " +
            "(X'B4000000000000000000000000000000', 5, NULL, 1, 32, NULL, 32, 'mine', 'QUEUED')"
        val outbox = "INSERT INTO outbox(message_id, recipient, kind, state, expires_at) VALUES (X'B4000000000000000000000000000000', ${peer(5)}, 'TEXT', 'QUEUED', 999)"
        val queries = listOf(
            peers, chats, texts, "SELECT hex(message_id) || state FROM outbox", "SELECT hex(message_id) || hex(sender) || deleted_at FROM deleted_message",
            "SELECT key || value FROM setting WHERE key <> 'stranger_sweep_wait'",
        )
        val rows = people + messages + own + outbox + "INSERT INTO setting(key, value) VALUES ('theme', 'dark')"
        // The same rows at schema 9, read before any migration.
        val old = Files.createTempFile("nine", ".db").toFile()
        val before = try {
            File("src/commonMain/sqldelight/databases/1.db").copyTo(old, overwrite = true)
            JdbcSqliteDriver("jdbc:sqlite:${old.path}", Properties()).use { nine ->
                schema.migrate(nine, 1, 9)
                rows.forEach { nine.execute(null, it, 0) }
                queries.map { nine.rows(it) }
            }
        } finally {
            old.delete()
        }

        val db = migrate(9, rows)

        assertEquals(listOf(12, 14, 2, 1, 1, 1), before.map { it.size }, "the test has data in every table it compares")
        assertEquals(before, queries.map { db.rows(it) })
        assertEquals(listOf<String?>("1", "10"), db.rows("SELECT chat_id FROM chat WHERE touched = 0 ORDER BY chat_id"))
        assertEquals(listOf<String?>("31"), db.rows("SELECT value FROM setting WHERE key = 'stranger_sweep_wait'"))
        assertEquals(listOf<String?>("0"), db.rows("SELECT CAST(count(*) AS TEXT) FROM media_message"))
        assertEquals(emptyList(), db.rows("PRAGMA foreign_key_check"))
    }

    /** The sweep waits after an update; a new database has nobody from before. */
    @Test
    fun theUpdateStartsTheWaitOfTheSweep() {
        val wait = "SELECT value FROM setting WHERE key = 'stranger_sweep_wait'"
        assertEquals(listOf<String?>("31"), migrate(before, people).rows(wait))
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).use { fresh ->
            schema.create(fresh)
            assertEquals(emptyList(), fresh.rows(wait))
        }
    }

    @Test
    fun aChatMadeAfterTheUpdateIsUntouched() {
        val db = migrate(before, people)
        db.execute(null, "INSERT INTO chat(kind, unread, last_activity) VALUES ('PRIVATE', 0, 1)", 0)
        assertEquals(listOf<String?>("0"), db.rows("SELECT touched FROM chat ORDER BY chat_id DESC LIMIT 1"))
    }

    @Test
    fun theMigratedFileEndsAsAFreshInstall() {
        assertEquals(before + 1, schema.version)
        val old = listOf("INSERT INTO chat(chat_id, kind, unread, last_activity) VALUES (1, 'LIVE', 0, 40)")
        for (version in 6L..before) assertSameAsFresh(migrate(version, old))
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
