package com.yet1other.bit.database

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.live.DefaultLiveDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 6 -> 7 (pin, archive, mute): from the committed schema 1 file, migrated to 6 by the fixed migrations and filled
 * with real rows, private chats with and without `user_wrote`, the Live row and Saved messages among them. As the
 * newest migration's test it also checks that the migrated file ends as a fresh install.
 */
class SchemaSevenMigrationTest {

    private val file: File = Files.createTempFile("schema", ".db").toFile()
    private val schema = AppDatabase.Schema.synchronous()
    private val old = run {
        File("src/commonMain/sqldelight/databases/1.db").copyTo(file, overwrite = true)
        JdbcSqliteDriver("jdbc:sqlite:${file.path}")
    }

    @AfterTest
    fun tearDown() {
        old.close()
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

    private fun SqlDriver.columns(table: String): List<String> =
        rows("SELECT name || ' ' || type || ' ' || \"notnull\" || ' ' || coalesce(dflt_value, '') || ' ' || pk FROM pragma_table_info('$table') ORDER BY cid")
            .filterNotNull()

    private fun SqlDriver.names(type: String): List<String> =
        rows("SELECT name FROM sqlite_master WHERE type = '$type' AND name NOT LIKE 'sqlite_%' ORDER BY name").filterNotNull()

    private fun fill() {
        listOf(
            "INSERT INTO peer(peer_id, first_seen, last_seen) VALUES (X'0101010101010101', 1, 2), (X'0202020202020202', 1, 2)",
            "INSERT INTO chat(chat_id, kind, peer_id, unread, last_activity, read_up_to, read_owed, user_wrote) VALUES " +
                "(1, 'PRIVATE', X'0101010101010101', 0, 30, X'B1', 1, 1), (2, 'PRIVATE', X'0202020202020202', 2, 20, NULL, 0, 0), " +
                "(3, 'LIVE', NULL, 0, 40, NULL, 0, 0), (4, 'SAVED', NULL, 0, 50, NULL, 0, 0)",
            "INSERT INTO message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, kind, body, status, delivered_at, hops, reply_to, read_at, sender_name) VALUES " +
                "(X'A1', 1, NULL, 1, 10, NULL, 10, 'TEXT', 'mine', 'READ', 11, NULL, NULL, 12, NULL), " +
                "(X'B1', 1, X'0101010101010101', 1, 30, 31, 30, 'TEXT', 'theirs', 'RECEIVED', NULL, 1, X'A1', NULL, NULL), " +
                "(X'B2', 2, X'0202020202020202', 1, 20, 21, 20, 'TEXT', 'only theirs', 'RECEIVED', NULL, 1, NULL, NULL, NULL), " +
                "(X'C1', 3, X'0404040404040404', 0, 40, 41, 40, 'TEXT', 'in the area', 'RECEIVED', NULL, 1, NULL, NULL, 'Alex'), " +
                "(X'E1', 4, NULL, 0, 50, NULL, 50, 'TEXT', 'a note', 'SENT', NULL, NULL, NULL, NULL, NULL)",
            "INSERT INTO live_seen VALUES (X'C1', 41)",
        ).forEach { old.execute(null, it, 0) }
    }

    /** Every column of schema 6, as text. */
    private fun content() = listOf(
        "SELECT hex(message_id) || '|' || chat_id || '|' || coalesce(hex(sender), '-') || '|' || sender_seq || '|' || sent_at || '|' || " +
            "coalesce(received_at, '-') || '|' || sort_key || '|' || kind || '|' || body || '|' || status || '|' || coalesce(delivered_at, '-') || " +
            "'|' || coalesce(hops, '-') || '|' || coalesce(hex(reply_to), '-') || '|' || coalesce(read_at, '-') || '|' || " +
            "coalesce(sender_name, '-') FROM message ORDER BY message_id",
        "SELECT chat_id || kind || coalesce(hex(peer_id), '-') || unread || '|' || last_activity || coalesce(hex(read_up_to), '-') || " +
            "read_owed || user_wrote FROM chat ORDER BY chat_id",
        "SELECT hex(peer_id) || first_seen || last_seen FROM peer ORDER BY peer_id",
        "SELECT hex(message_id) || seen_at FROM live_seen",
    ).map { old.rows(it) }

    @Test
    fun schemaSixKeepsEveryRowAndEndsAsAFreshInstall() = runTest {
        schema.migrate(old, 1, 6)
        fill()
        val before = content()
        assertTrue(before.all { rows -> rows.isNotEmpty() && rows.all { it != null } }, "the test data covers every table")

        schema.migrate(old, 6, 7)

        assertEquals(before, content())
        assertEquals(
            listOf("1|0|0|0", "2|0|0|0", "3|0|0|0", "4|0|0|0"),
            old.rows("SELECT chat_id || '|' || pinned || '|' || archived || '|' || muted FROM chat ORDER BY chat_id"),
            "every chat starts unpinned, in Chats and not muted",
        )
        val dispatchers = AppDispatchers(io = StandardTestDispatcher(testScheduler))
        val database = AppDatabase(old)
        assertEquals(listOf(List(8) { 1.toByte() }), DefaultChatDao(database, dispatchers).peersUserWroteTo().map { it.toList() })
        assertEquals(listOf("in the area"), DefaultLiveDao(database, dispatchers).entries().first().map { it.body })

        val fresh = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { schema.create(it) }
        assertEquals(7, schema.version)
        assertEquals(fresh.names("table"), old.names("table"))
        assertEquals(fresh.names("index"), old.names("index"))
        for (table in fresh.names("table")) assertEquals(fresh.columns(table), old.columns(table), table)
    }
}
