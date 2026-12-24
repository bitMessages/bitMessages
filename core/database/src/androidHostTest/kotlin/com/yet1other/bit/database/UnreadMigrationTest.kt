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

/** 12 -> 13: `chat.unread`, a count of the newest by arrival, becomes a mark on those messages. */
class UnreadMigrationTest {

    private val file: File = Files.createTempFile("schema", ".db").toFile()
    private val schema = AppDatabase.Schema.synchronous()
    private var migrated: JdbcSqliteDriver? = null

    @AfterTest
    fun tearDown() {
        migrated?.close()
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

    private fun migrate(rows: List<String>): JdbcSqliteDriver {
        File("src/commonMain/sqldelight/databases/1.db").copyTo(file, overwrite = true)
        JdbcSqliteDriver("jdbc:sqlite:${file.path}", Properties()).use { old ->
            schema.migrate(old, 1, 12)
            rows.forEach { old.execute(null, it, 0) }
        }
        return JdbcSqliteDriver("jdbc:sqlite:${file.path}", foreignKeysOn()).also {
            migrated = it
            schema.migrate(it, 12, schema.version)
        }
    }

    private fun peer(n: Int) = "X'${n.toString().padStart(16, '0')}'"

    private fun chat(n: Int, unread: Int) = listOf(
        "INSERT INTO peer(peer_id, first_seen, last_seen) VALUES (${peer(n)}, 1, 2)",
        "INSERT INTO chat(chat_id, kind, peer_id, unread, last_activity) VALUES ($n, 'PRIVATE', ${peer(n)}, $unread, 1)",
    )

    private fun message(chat: Int, body: String, sortKey: Int, mine: Boolean = false) =
        "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, sort_key, body, status) VALUES (randomblob(16), $chat, " +
            (if (mine) "NULL" else peer(chat)) + ", $sortKey, 1, $sortKey, '$body', '${if (mine) "QUEUED" else "RECEIVED"}')"

    @Test
    fun theNewestByArrivalAreMarkedAndNoOthers() {
        val db = migrate(
            chat(1, unread = 2) + chat(2, unread = 0) + chat(3, unread = 9) + chat(4, unread = 1) + listOf(
                message(1, "a", 10), message(1, "b", 30), message(2, "c", 1), message(1, "mine", 40, mine = true),
                // Came last, shown first.
                message(1, "late", 5), message(3, "d", 1), message(1, "mine too", 50, mine = true), message(3, "e", 2),
            ),
        )

        assertEquals(listOf<String?>("b", "d", "e", "late"), db.rows("SELECT body FROM private_message WHERE unread = 1 ORDER BY body"))
        assertEquals(listOf<String?>("0"), db.rows("SELECT DISTINCT CAST(unread AS TEXT) FROM chat"))
        assertEquals(emptyList(), db.rows("PRAGMA foreign_key_check"))
    }

    /** One step for each unread message, not one read of the chat for each message: this would take minutes. */
    @Test
    fun aLongChatThatIsAllUnreadIsQuick() {
        val many = "WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < 20000) " +
            "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, sort_key, body, status) " +
            "SELECT randomblob(16), 1, ${peer(1)}, i, 1, i, 'x', 'RECEIVED' FROM n"
        val db = migrate(chat(1, unread = 20_000) + many)

        assertEquals(listOf<String?>("20000"), db.rows("SELECT CAST(count(*) AS TEXT) FROM private_message WHERE unread = 1"))
    }
}
