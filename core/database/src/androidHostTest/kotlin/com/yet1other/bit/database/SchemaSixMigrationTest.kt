package com.yet1other.bit.database

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.live.DefaultLiveDao
import com.yet1other.bit.database.live.LiveKind
import com.yet1other.bit.database.live.NewLiveEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 5 -> 6: from the committed schema 1 file, migrated to 5 by the fixed migrations and filled with real rows. */
class SchemaSixMigrationTest {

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
            "INSERT INTO peer(peer_id, first_seen, last_seen) VALUES (X'0101010101010101', 1, 2), (X'0202020202020202', 1, 2), (X'0303030303030303', 1, 2)",
            "INSERT INTO chat(chat_id, kind, peer_id, last_activity, read_up_to, read_owed) VALUES " +
                "(1, 'PRIVATE', X'0101010101010101', 30, X'B1', 1), (2, 'PRIVATE', X'0202020202020202', 20, NULL, 0), " +
                "(3, 'PRIVATE', X'0303030303030303', 10, NULL, 0)",
            "INSERT INTO message(message_id, chat_id, sender, sender_seq, sent_at, sort_key, kind, body, status, delivered_at, reply_to, read_at) VALUES " +
                "(X'A1', 1, NULL, 1, 10, 10, 'TEXT', 'mine', 'READ', 11, NULL, 12), " +
                "(X'B1', 1, X'0101010101010101', 1, 30, 30, 'TEXT', 'theirs', 'RECEIVED', NULL, X'A1', NULL), " +
                "(X'B2', 2, X'0202020202020202', 1, 20, 20, 'TEXT', 'only theirs', 'RECEIVED', NULL, NULL, NULL)",
            "INSERT INTO outbox(message_id, recipient, kind, state, expires_at) VALUES (X'A1', X'0101010101010101', 'PRIVATE_TEXT', 'DONE', 99)",
            "INSERT INTO reaction VALUES (X'A1', X'0101010101010101', 'ok', 0)",
            "INSERT INTO reaction_set VALUES (X'A1', X'0101010101010101', 5, X'E1')",
            "INSERT INTO deleted_message VALUES (X'D1', X'0101010101010101', 40)",
        ).forEach { old.execute(null, it, 0) }
    }

    /** Every column of schema 5, as text. */
    private fun content() = listOf(
        "SELECT hex(message_id) || '|' || chat_id || '|' || coalesce(hex(sender), '-') || '|' || sender_seq || '|' || sent_at || '|' || " +
            "coalesce(received_at, '-') || '|' || sort_key || '|' || kind || '|' || body || '|' || status || '|' || coalesce(delivered_at, '-') || " +
            "'|' || coalesce(hops, '-') || '|' || coalesce(hex(reply_to), '-') || '|' || coalesce(read_at, '-') FROM message ORDER BY message_id",
        "SELECT chat_id || kind || hex(peer_id) || unread || '|' || last_activity || coalesce(hex(read_up_to), '-') || read_owed FROM chat ORDER BY chat_id",
        "SELECT hex(peer_id) || first_seen || last_seen FROM peer ORDER BY peer_id",
        "SELECT outbox_id || hex(message_id) || hex(recipient) || kind || state || attempts || expires_at FROM outbox ORDER BY outbox_id",
        "SELECT hex(message_id) || hex(reactor) || emoji || position FROM reaction",
        "SELECT hex(message_id) || hex(reactor) || version || hex(event_id) FROM reaction_set",
        "SELECT hex(message_id) || hex(sender) || deleted_at FROM deleted_message",
    ).map { old.rows(it) }

    @Test
    fun schemaFiveKeepsEveryRowAndEndsAsAFreshInstall() = runTest {
        schema.migrate(old, 1, 5)
        fill()
        val before = content()
        assertTrue(before.all { rows -> rows.isNotEmpty() && rows.all { it != null } }, "the test data covers every table")

        schema.migrate(old, 5, 6)

        assertEquals(before, content())
        val dispatchers = AppDispatchers(io = StandardTestDispatcher(testScheduler))
        val database = AppDatabase(old)
        val chats = DefaultChatDao(database, dispatchers)
        assertEquals(
            listOf(List(8) { 1.toByte() }),
            chats.peersUserWroteTo().map { it.toList() },
            "not the chat with only the peer's messages, nor the empty one",
        )

        val live = DefaultLiveDao(database, dispatchers)
        assertTrue(live.insert(NewLiveEntry(ByteArray(16) { 9 }, ByteArray(16) { 4 }, "Alex", LiveKind.TEXT, "hi", null, 50, 50), 50))
        assertEquals("Alex", live.entries().first().single().sender_name)
        assertEquals(3, chats.chatSummaries().first().size)

        // Schema 7 only adds the assistant table (SchemaSevenMigrationTest); with it this file is a fresh install.
        schema.migrate(old, 6, 7)
        val fresh = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { schema.create(it) }
        assertEquals(7, schema.version)
        assertEquals(fresh.names("table"), old.names("table"))
        assertEquals(fresh.names("index"), old.names("index"))
        for (table in fresh.names("table")) assertEquals(fresh.columns(table), old.columns(table), table)
    }
}
