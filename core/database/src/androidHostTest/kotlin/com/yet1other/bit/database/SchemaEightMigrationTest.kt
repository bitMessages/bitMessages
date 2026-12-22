package com.yet1other.bit.database

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.live.DefaultLiveDao
import com.yet1other.bit.database.message.DefaultMessageDao
import com.yet1other.bit.database.message.PeerDelete
import com.yet1other.bit.database.saved.DefaultSavedDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
 * 7 -> 8 (`message` becomes `private_message`, `live_message` and `saved_message`): the committed schema 1 file,
 * migrated to 7 and filled with every status and kind of row, then migrated with foreign keys on, as the app's drivers
 * do. As the newest migration's test it also checks that the migrated file ends as a fresh install.
 */
class SchemaEightMigrationTest {

    private val file: File = Files.createTempFile("schema", ".db").toFile()
    private val schema = AppDatabase.Schema.synchronous()
    private val url get() = "jdbc:sqlite:${file.path}"
    private var migrated: JdbcSqliteDriver? = null

    private val peer = "X'0101010101010101'"
    private val author = "X'04040404040404040404040404040404'"

    private fun id(n: String) = "X'${n.padEnd(32, '0')}'"
    private fun bytes(n: String) = n.padEnd(32, '0').chunked(2).map { it.toInt(16).toByte() }.toByteArray()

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

    private fun SqlDriver.columns(table: String): List<String> =
        rows("SELECT name || ' ' || type || ' ' || \"notnull\" || ' ' || coalesce(dflt_value, '') || ' ' || pk FROM pragma_table_info('$table') ORDER BY cid")
            .filterNotNull()

    private fun SqlDriver.references(table: String): List<String> =
        rows("SELECT \"from\" || ' ' || \"table\" || ' ' || on_delete FROM pragma_foreign_key_list('$table') ORDER BY id").filterNotNull()

    private fun SqlDriver.names(type: String): List<String> =
        rows("SELECT name FROM sqlite_master WHERE type = '$type' AND name NOT LIKE 'sqlite_%' ORDER BY name").filterNotNull()

    /** A schema 7 file with [statements], as an app without foreign keys left it, migrated by one that has them. */
    private fun migrate(vararg statements: String): JdbcSqliteDriver {
        File("src/commonMain/sqldelight/databases/1.db").copyTo(file, overwrite = true)
        JdbcSqliteDriver(url, Properties()).use { old ->
            schema.migrate(old, 1, 7)
            statements.forEach { old.execute(null, it, 0) }
        }
        return JdbcSqliteDriver(url, foreignKeysOn()).also {
            migrated = it
            assertEquals(listOf<String?>("1"), it.rows("PRAGMA foreign_keys"), "the migration runs with foreign keys on")
            schema.migrate(it, 7, 8)
        }
    }

    private val chats = "INSERT INTO chat(chat_id, kind, peer_id, unread, last_activity) VALUES " +
        "(1, 'PRIVATE', $peer, 1, 30), (2, 'LIVE', NULL, 0, 40), (3, 'SAVED', NULL, 0, 50)"
    private val peers = "INSERT INTO peer(peer_id, first_seen, last_seen) VALUES ($peer, 1, 2)"
    private val into = "INSERT INTO message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, kind, body, status, " +
        "delivered_at, hops, reply_to, read_at, sender_name) VALUES "

    private fun TestScope.dispatchers() = AppDispatchers(io = StandardTestDispatcher(testScheduler))

    @Test
    fun everyRowGoesToTheTableOfItsChatAndAnOrphanGoesAway() = runTest {
        val db = migrate(
            peers,
            chats,
            into +
                "(${id("A1")}, 1, NULL, 1, 10, NULL, 10, 'TEXT', 'queued', 'QUEUED', NULL, NULL, NULL, NULL, NULL), " +
                "(${id("A2")}, 1, NULL, 2, 11, NULL, 11, 'TEXT', 'sending', 'SENDING', NULL, NULL, NULL, NULL, NULL), " +
                "(${id("A3")}, 1, NULL, 3, 12, NULL, 12, 'TEXT', 'sent', 'SENT', NULL, NULL, ${id("B1")}, NULL, NULL), " +
                "(${id("A4")}, 1, NULL, 4, 13, NULL, 13, 'TEXT', 'delivered', 'DELIVERED', 14, NULL, NULL, NULL, NULL), " +
                "(${id("A5")}, 1, NULL, 5, 14, NULL, 14, 'TEXT', 'read', 'READ', 15, NULL, NULL, 16, NULL), " +
                "(${id("B1")}, 1, $peer, 1, 30, 31, 30, 'TEXT', 'theirs', 'RECEIVED', NULL, 1, ${id("A1")}, NULL, NULL), " +
                "(${id("C1")}, 2, $author, 0, 40, 41, 40, 'TEXT', 'in the area', 'RECEIVED', NULL, NULL, ${id("C2")}, NULL, 'Alex'), " +
                "(${id("C2")}, 2, NULL, 0, 42, NULL, 42, 'TEXT', 'my live', 'SENT', NULL, NULL, NULL, NULL, NULL), " +
                "(${id("C3")}, 2, $author, 0, 43, 43, 43, 'SYSTEM', 'JOINED', 'RECEIVED', NULL, NULL, NULL, NULL, 'Alex'), " +
                "(${id("C4")}, 2, NULL, 0, 44, NULL, 44, 'SYSTEM', 'LEFT', 'SENT', NULL, NULL, NULL, NULL, NULL), " +
                "(${id("E1")}, 3, NULL, 0, 50, NULL, 50, 'TEXT', 'a note', 'SAVED', NULL, NULL, NULL, NULL, NULL), " +
                "(${id("E2")}, 3, NULL, 0, 51, NULL, 51, 'TEXT', 'a copy', 'SAVED', NULL, NULL, NULL, NULL, '3F2A'), " +
                // Its chat is gone, which nothing refused while foreign keys were off.
                "(${id("F1")}, 999, NULL, 1, 60, NULL, 60, 'TEXT', 'orphan', 'SENT', NULL, NULL, NULL, NULL, NULL)",
        )

        assertEquals(
            listOf<String?>(
                "A1|1|-|1|10|-|10|queued|QUEUED|-|-|-|-",
                "A2|1|-|2|11|-|11|sending|SENDING|-|-|-|-",
                "A3|1|-|3|12|-|12|sent|SENT|-|-|B1|-",
                "A4|1|-|4|13|-|13|delivered|DELIVERED|14|-|-|-",
                "A5|1|-|5|14|-|14|read|READ|15|-|-|16",
                "B1|1|0101010101010101|1|30|31|30|theirs|RECEIVED|-|1|A1|-",
            ),
            db.rows(
                "SELECT substr(hex(message_id), 1, 2) || '|' || chat_id || '|' || coalesce(nullif(hex(sender), ''), '-') || '|' || sender_seq || '|' || " +
                    "sent_at || '|' || coalesce(received_at, '-') || '|' || sort_key || '|' || body || '|' || status || '|' || " +
                    "coalesce(delivered_at, '-') || '|' || coalesce(hops, '-') || '|' || coalesce(nullif(substr(hex(reply_to), 1, 2), ''), '-') || '|' || " +
                    "coalesce(read_at, '-') FROM private_message ORDER BY message_id",
            ),
        )
        assertEquals(
            listOf<String?>(
                "C1|2|04040404040404040404040404040404|40|41|40|TEXT|in the area|RECEIVED|C2|Alex",
                "C2|2|-|42|-|42|TEXT|my live|SENT|-|-",
                "C3|2|04040404040404040404040404040404|43|43|43|SYSTEM|JOINED|RECEIVED|-|Alex",
                "C4|2|-|44|-|44|SYSTEM|LEFT|SENT|-|-",
            ),
            db.rows(
                "SELECT substr(hex(message_id), 1, 2) || '|' || chat_id || '|' || coalesce(nullif(hex(sender), ''), '-') || '|' || sent_at || '|' || " +
                    "coalesce(received_at, '-') || '|' || sort_key || '|' || kind || '|' || body || '|' || status || '|' || " +
                    "coalesce(nullif(substr(hex(reply_to), 1, 2), ''), '-') || '|' || coalesce(sender_name, '-') FROM live_message ORDER BY message_id",
            ),
        )
        assertEquals(
            listOf<String?>("E1|3|50|50|a note|-|-", "E2|3|51|51|a copy|-|3F2A"),
            db.rows(
                "SELECT substr(hex(message_id), 1, 2) || '|' || chat_id || '|' || sent_at || '|' || sort_key || '|' || body || '|' || " +
                    "coalesce(nullif(hex(reply_to), ''), '-') || '|' || coalesce(forwarded_from, '-') FROM saved_message ORDER BY message_id",
            ),
        )

        val database = AppDatabase(db)
        assertEquals(6, DefaultMessageDao(database, dispatchers()).messages(1).first().size)
        assertEquals(4, DefaultLiveDao(database, dispatchers()).entries().first().size)
        assertEquals(listOf("a note", "a copy"), DefaultSavedDao(database, dispatchers()).messages().first().map { it.body })
    }

    /**
     * The unread count asks which messages came after a removed one, by rowid. Here the first to arrive sorts last, so
     * a copy in display order would call the unread message older than the read one and clear its badge.
     */
    @Test
    fun theOrderOfArrivalSurvivesSoTheUnreadCountStaysRight() = runTest {
        val db = migrate(
            peers,
            chats, // one unread: the second to arrive
            into +
                "(${id("B1")}, 1, $peer, 2, 100, 100, 100, 'TEXT', 'came first, read', 'RECEIVED', NULL, 0, NULL, NULL, NULL), " +
                "(${id("B2")}, 1, $peer, 1, 50, 101, 50, 'TEXT', 'came late, unread', 'RECEIVED', NULL, 0, NULL, NULL, NULL)",
        )
        val database = AppDatabase(db)

        DefaultMessageDao(database, dispatchers())
            .applyPeerDelete(PeerDelete(bytes("D1"), ByteArray(8) { 1 }, listOf(bytes("B1")), receivedAtMs = 200))

        assertEquals(listOf(1L), DefaultChatDao(database, dispatchers()).chatSummaries().first().map { it.unread })
    }

    @Test
    fun theMigratedFileEndsAsAFreshInstallAndRefusesRowsOfAnotherKind() {
        val db = migrate(peers, chats)

        val fresh = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { schema.create(it) }
        assertEquals(8, schema.version)
        assertEquals(fresh.names("table"), db.names("table"))
        assertEquals(fresh.names("index"), db.names("index"))
        for (table in fresh.names("table")) {
            assertEquals(fresh.columns(table), db.columns(table), table)
            assertEquals(fresh.references(table), db.references(table), table)
        }
        for (table in listOf("private_message", "live_message", "saved_message")) {
            assertEquals(checks(fresh, table), checks(db, table), "the CHECKs of $table")
        }

        val columns = "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, sort_key, body, status) VALUES "
        fun refused(row: String, why: String) {
            val e = assertFailsWith<Exception> { db.execute(null, columns + row, 0) }
            assertTrue(why in e.message.orEmpty(), e.message)
        }
        refused("(${id("91")}, 1, $author, 1, 1, 1, 'a fingerprint', 'RECEIVED')", "CHECK")
        refused("(${id("92")}, 1, NULL, 1, 1, 1, 'mine, received', 'RECEIVED')", "CHECK")
        refused("(${id("93")}, 1, $peer, 1, 1, 1, 'theirs, sent', 'SENT')", "CHECK")
        refused("(${id("94")}, 999, NULL, 1, 1, 1, 'no chat', 'SENT')", "FOREIGN KEY")

        db.execute(null, "INSERT INTO saved_message(message_id, chat_id, sent_at, sort_key, body) VALUES (${id("E1")}, 3, 1, 1, 'a note')", 0)
        db.execute(null, "DELETE FROM chat WHERE chat_id = 3", 0)
        assertEquals(listOf<String?>("0"), db.rows("SELECT count(*) FROM saved_message"), "a chat takes its messages with it")
    }

    private fun checks(driver: SqlDriver, table: String): List<String> =
        driver.rows("SELECT sql FROM sqlite_master WHERE name = '$table'").single().orEmpty().lines().map { it.trim() }.filter { it.startsWith("CHECK") }
}
