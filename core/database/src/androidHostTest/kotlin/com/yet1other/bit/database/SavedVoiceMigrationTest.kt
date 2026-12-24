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
 * 11 -> 12 (ADR-052 amendment 1: `saved_voice`), with foreign keys on, as the app's drivers do. As the newest migration's test it
 * also checks that the migrated file ends as a fresh install, from every schema with Live rows.
 */
class SavedVoiceMigrationTest {

    /** The schema before `saved_voice`: the only number to change here when the migration gets another one. */
    private val before = 11L

    private val file: File = Files.createTempFile("schema", ".db").toFile()
    private val schema = AppDatabase.Schema.synchronous()
    private val url get() = "jdbc:sqlite:${file.path}"
    private var migrated: JdbcSqliteDriver? = null

    private val peer = "X'0101010101010101'"

    private fun id(n: String) = "X'${n.padEnd(32, '0')}'"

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

    /** Rows of every kind a phone at schema 11 has: a private chat with a text, Saved with notes, one forwarded, one replying. */
    private val rowsOfEleven = listOf(
        "INSERT INTO peer(peer_id, nickname, first_seen, last_seen) VALUES ($peer, 'Alex', 1, 2)",
        "INSERT INTO chat(chat_id, kind, peer_id, unread, last_activity, user_wrote, touched) VALUES (1, 'PRIVATE', $peer, 0, 30, 1, 1)",
        "INSERT INTO chat(chat_id, kind, peer_id, unread, last_activity) VALUES (2, 'SAVED', NULL, 0, 50)",
        "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, body, status) VALUES " +
            "(${id("B1")}, 1, $peer, 1, 30, 31, 30, 'theirs', 'RECEIVED')",
        "INSERT INTO saved_message(message_id, chat_id, sent_at, sort_key, body, reply_to, forwarded_from) VALUES " +
            "(${id("C1")}, 2, 40, 40, 'a note', NULL, NULL), (${id("C2")}, 2, 41, 41, 'from Alex', NULL, 'Alex'), " +
            "(${id("C3")}, 2, 42, 42, 'an answer', ${id("C1")}, NULL)",
        "INSERT INTO setting(key, value) VALUES ('saved_erase_on_wipe', 'off')",
    )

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

    private fun SqlDriver.voice(message: String, duration: String = "1000", waveform: String = "X'0102'", data: String = "X'0300AABB'") =
        execute(null, "INSERT INTO saved_voice(message_id, codec, duration_ms, waveform, data) VALUES ($message, 2, $duration, $waveform, $data)", 0)

    @Test
    fun everythingOfElevenStaysAndHasNoVoice() {
        val texts = "SELECT hex(message_id) || '|' || chat_id || '|' || sort_key || '|' || body || '|' || coalesce(hex(reply_to), '-') || '|' || " +
            "coalesce(forwarded_from, '-') FROM saved_message ORDER BY sort_key"
        val queries = listOf(
            texts,
            "SELECT body || '|' || status FROM private_message",
            "SELECT chat_id || kind || '|' || last_activity || '|' || touched FROM chat ORDER BY chat_id",
            "SELECT key || '=' || value FROM setting WHERE key = 'saved_erase_on_wipe'",
        )
        val old = Files.createTempFile("eleven", ".db").toFile()
        val atEleven = try {
            File("src/commonMain/sqldelight/databases/1.db").copyTo(old, overwrite = true)
            JdbcSqliteDriver("jdbc:sqlite:${old.path}", Properties()).use { eleven ->
                schema.migrate(eleven, 1, before)
                rowsOfEleven.forEach { eleven.execute(null, it, 0) }
                queries.map { eleven.rows(it) }
            }
        } finally {
            old.delete()
        }

        val db = migrate(before, rowsOfEleven)

        assertEquals(listOf(3, 1, 2, 1), atEleven.map { it.size }, "the test has data in every table it compares")
        assertEquals(atEleven, queries.map { db.rows(it) })
        assertEquals(listOf<String?>("0"), db.rows("SELECT CAST(count(*) AS TEXT) FROM saved_voice"))
        assertEquals(emptyList(), db.rows("PRAGMA foreign_key_check"))
    }

    @Test
    fun aVoiceNoteGoesWithItsSavedRowAndItsChat() {
        val db = migrate(before, rowsOfEleven)
        db.execute(null, "INSERT INTO saved_message(message_id, chat_id, sent_at, sort_key, body) VALUES (${id("C4")}, 2, 43, 43, '')", 0)
        db.execute(null, "INSERT INTO saved_message(message_id, chat_id, sent_at, sort_key, body) VALUES (${id("C5")}, 2, 44, 44, '')", 0)
        db.voice(id("C4"))
        db.voice(id("C5"))

        db.execute(null, "DELETE FROM saved_message WHERE message_id = ${id("C4")}", 0)
        assertEquals(listOf<String?>(id("C5").removePrefix("X'").removeSuffix("'")), db.rows("SELECT hex(message_id) FROM saved_voice"))

        db.execute(null, "DELETE FROM chat WHERE kind = 'SAVED'", 0)
        assertEquals(listOf<String?>("0", "0"), db.rows("SELECT CAST(count(*) AS TEXT) FROM saved_voice UNION ALL SELECT count(*) FROM saved_message"))
        assertEquals(listOf<String?>("theirs"), db.rows("SELECT body FROM private_message"))
    }

    @Test
    fun savedVoiceRefusesWhatCannotBe() {
        val db = migrate(before, rowsOfEleven)
        db.execute(null, "INSERT INTO saved_message(message_id, chat_id, sent_at, sort_key, body) VALUES (${id("C4")}, 2, 43, 43, '')", 0)

        fun refused(why: String, block: () -> Unit) {
            val e = assertFailsWith<Exception>(why) { block() }
            assertTrue(why in e.message.orEmpty(), e.message)
        }

        refused("FOREIGN KEY") { db.voice(id("B1")) }
        refused("duration_ms BETWEEN 1 AND 60000") { db.voice(id("C4"), duration = "0") }
        refused("duration_ms BETWEEN 1 AND 60000") { db.voice(id("C4"), duration = "60001") }
        refused("length(waveform) BETWEEN 1 AND 64") { db.voice(id("C4"), waveform = "X''") }
        refused("length(waveform) BETWEEN 1 AND 64") { db.voice(id("C4"), waveform = "zeroblob(65)") }
        refused("length(data) BETWEEN 1 AND 95232") { db.voice(id("C4"), data = "X''") }
        refused("length(data) BETWEEN 1 AND 95232") { db.voice(id("C4"), data = "zeroblob(95233)") }

        db.voice(id("C4"), duration = "60000", waveform = "zeroblob(64)", data = "zeroblob(95232)")
        refused("UNIQUE") { db.voice(id("C4")) }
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
