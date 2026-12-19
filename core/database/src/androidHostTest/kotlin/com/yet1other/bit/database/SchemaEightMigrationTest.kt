package com.yet1other.bit.database

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.live.DefaultLiveDao
import com.yet1other.bit.database.message.DefaultMessageDao
import com.yet1other.bit.database.saved.DefaultSavedDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * 7 -> 8 (split `message` into `private_message`, `live_message`, `saved_message`, enforce CHECKs and foreign keys):
 * migrates from the committed schema 1 file to 7, fills every kind plus an orphan row whose chat is gone, migrates to
 * 8, and verifies rows, dropped orphan, CHECK/FK enforcement, and parity with a fresh install.
 */
class SchemaEightMigrationTest {

    private val file: File = Files.createTempFile("schema8", ".db").toFile()
    private val schema = AppDatabase.Schema.synchronous()
    private val old = run {
        File("src/commonMain/sqldelight/databases/1.db").copyTo(file, overwrite = true)
        JdbcSqliteDriver("jdbc:sqlite:${file.path}").also {
            it.execute(null, "PRAGMA foreign_keys = OFF", 0)
        }
    }

    @AfterTest
    fun tearDown() {
        old.close()
        file.delete()
    }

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

    private fun fillSchemaSeven() {
        listOf(
            "INSERT INTO peer(peer_id, first_seen, last_seen) VALUES (X'0101010101010101', 1, 2)",
            "INSERT INTO chat(chat_id, kind, peer_id, unread, last_activity, read_up_to, read_owed, user_wrote, pinned, archived, muted) VALUES " +
                "(1, 'PRIVATE', X'0101010101010101', 0, 30, NULL, 0, 1, 0, 0, 0), " +
                "(2, 'LIVE', NULL, 0, 40, NULL, 0, 0, 0, 0, 0), " +
                "(3, 'SAVED', NULL, 0, 50, NULL, 0, 0, 0, 0, 0)",
            "INSERT INTO message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, kind, body, status, delivered_at, hops, reply_to, read_at, sender_name) VALUES " +
                "(X'A1000000000000000000000000000001', 1, NULL, 1, 10, NULL, 10, 'TEXT', 'mine', 'READ', 11, NULL, NULL, 12, NULL), " +
                "(X'B1000000000000000000000000000001', 1, X'0101010101010101', 1, 30, 31, 30, 'TEXT', 'theirs', 'RECEIVED', NULL, 1, X'A1000000000000000000000000000001', NULL, NULL), " +
                "(X'C1000000000000000000000000000001', 2, X'04040404040404040404040404040404', 0, 40, 41, 40, 'TEXT', 'in the area', 'RECEIVED', NULL, NULL, NULL, NULL, 'Alex'), " +
                "(X'E1000000000000000000000000000001', 3, NULL, 0, 50, NULL, 50, 'TEXT', 'a note', 'SAVED', NULL, NULL, NULL, NULL, '3F2A'), " +
                // Orphan whose chat does not exist (possible before foreign keys were enforced): must be dropped.
                "(X'F1000000000000000000000000000001', 999, NULL, 1, 60, NULL, 60, 'TEXT', 'orphan', 'SENT', NULL, NULL, NULL, NULL, NULL)",
        ).forEach { old.execute(null, it, 0) }
    }

    @Test
    fun schemaSevenSplitsMessageTableAndEnforcesInvariants() = runTest {
        schema.migrate(old, 1, 7)
        fillSchemaSeven()

        schema.migrate(old, 7, 8)
        old.close()
        val reopened = JdbcSqliteDriver("jdbc:sqlite:${file.path}", Properties().apply { put("foreign_keys", "true") })
        try {
            assertTrue("message" !in reopened.names("table"), "old message table must be dropped")
            val dispatchers = AppDispatchers(io = StandardTestDispatcher(testScheduler))
            val database = AppDatabase(reopened)
            assertEquals(listOf("mine", "theirs"), DefaultMessageDao(database, dispatchers).messages(1).first().map { it.body })
            assertEquals(listOf("in the area" to "Alex"), DefaultLiveDao(database, dispatchers).entries().first().map { it.body to it.sender_name })
            assertEquals(listOf("a note" to "3F2A"), DefaultSavedDao(database, dispatchers).messages().first().map { it.body to it.forwarded_from })

            // CHECK: private_message rejects a 16-byte sender (must be NULL or 8 bytes).
            assertFailsWith<Exception> {
                reopened.execute(
                    null,
                    "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, body, status, delivered_at, hops, reply_to, read_at) " +
                        "VALUES (X'99', 1, X'0102030405060708090A0B0C0D0E0F10', 1, 1, 1, 1, 'bad', 'RECEIVED', NULL, 0, NULL, NULL)",
                    0,
                )
            }
            // FK: private_message rejects a missing chat_id when foreign keys are on.
            assertFailsWith<Exception> {
                reopened.execute(
                    null,
                    "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, body, status, delivered_at, hops, reply_to, read_at) " +
                        "VALUES (X'98', 999, NULL, 1, 1, NULL, 1, 'bad', 'SENT', NULL, NULL, NULL, NULL)",
                    0,
                )
            }

            val fresh = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { schema.create(it) }
            assertEquals(8, schema.version)
            assertEquals(fresh.names("table"), reopened.names("table"))
            assertEquals(fresh.names("index"), reopened.names("index"))
            for (table in fresh.names("table")) assertEquals(fresh.columns(table), reopened.columns(table), table)
        } finally {
            reopened.close()
        }
    }
}
