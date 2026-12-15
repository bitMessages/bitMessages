package com.yet1other.bit.database

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.assistant.DefaultAssistantDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** 6 -> 7 (ADR-050): the assistant table is added; every row of schema 6 stays as it was. */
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

    private fun content() = listOf(
        "SELECT hex(message_id) || '|' || chat_id || '|' || body || '|' || coalesce(sender_name, '-') FROM message ORDER BY message_id",
        "SELECT chat_id || kind || coalesce(hex(peer_id), '-') || user_wrote FROM chat ORDER BY chat_id",
        "SELECT key || value FROM setting ORDER BY key",
    ).map { old.rows(it) }

    @Test
    fun schemaSixRowsStayAndTheAssistantTableIsEmptyAndUsable() = runTest {
        schema.migrate(old, 1, 6)
        listOf(
            "INSERT INTO peer(peer_id, first_seen, last_seen) VALUES (X'0101010101010101', 1, 2)",
            "INSERT INTO chat(chat_id, kind, peer_id, last_activity, user_wrote) VALUES (1, 'PRIVATE', X'0101010101010101', 30, 1)",
            "INSERT INTO message(message_id, chat_id, sender, sender_seq, sent_at, sort_key, kind, body, status) VALUES " +
                "(X'A1', 1, NULL, 1, 10, 10, 'TEXT', 'mine', 'SENT')",
            "INSERT INTO setting(key, value) VALUES ('theme', 'dark')",
        ).forEach { old.execute(null, it, 0) }
        val before = content()

        schema.migrate(old, 6, 7)

        assertEquals(before, content())
        val dao = DefaultAssistantDao(AppDatabase(old), AppDispatchers(io = StandardTestDispatcher(testScheduler)))
        assertEquals(emptyList(), dao.messages().first())
        val id = dao.insert(true, "hello", null, null, null, newChat = false, createdAtMs = 5)
        assertEquals("hello", dao.message(id)?.body)
    }
}
