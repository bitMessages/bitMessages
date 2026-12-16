package com.yet1other.bit.database

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.chat.DefaultChatDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Task 6: `chat.unread` exists since schema 1 and no earlier version wrote anything but 0 to it (every insert sets 0,
 * nothing updates it). So after an update the messages already on the phone are not unread: the badges start empty
 * and only messages that arrive from then on count.
 */
class UnreadAfterUpdateTest {

    private val file: File = Files.createTempFile("schema", ".db").toFile()
    private val old = run {
        File("src/commonMain/sqldelight/databases/1.db").copyTo(file, overwrite = true)
        JdbcSqliteDriver("jdbc:sqlite:${file.path}")
    }

    @AfterTest
    fun tearDown() {
        old.close()
        file.delete()
    }

    @Test
    fun peerMessagesStoredBeforeTheUpdateAreNotUnread() = runTest {
        val schema = AppDatabase.Schema.synchronous()
        schema.migrate(old, 1, 6)
        listOf(
            "INSERT INTO peer(peer_id, first_seen, last_seen) VALUES (X'0101010101010101', 1, 2)",
            // As insertPrivateChat wrote it before schema 7.
            "INSERT INTO chat(kind, peer_id, unread, last_activity) VALUES ('PRIVATE', X'0101010101010101', 0, 30)",
            "INSERT INTO message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, kind, body, status) VALUES " +
                "(X'B1', 1, X'0101010101010101', 1, 20, 21, 20, 'TEXT', 'old', 'RECEIVED'), " +
                "(X'B2', 1, X'0101010101010101', 2, 30, 31, 30, 'TEXT', 'also old', 'RECEIVED')",
        ).forEach { old.execute(null, it, 0) }

        schema.migrate(old, 6, schema.version)

        val chats = DefaultChatDao(AppDatabase(old), AppDispatchers(io = StandardTestDispatcher(testScheduler)))
        assertEquals(listOf(0L), chats.chatSummaries().first().map { it.unread })
    }
}
