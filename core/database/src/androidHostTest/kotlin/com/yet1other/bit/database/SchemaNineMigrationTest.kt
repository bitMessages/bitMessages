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
 * 8 -> 9 (ADR-055 §6: the announce of a peer, the avatars, and `live_message` copied for its new columns and CHECKs),
 * with foreign keys on, as the app's drivers do. As the newest migration's test it also checks that the migrated file
 * ends as a fresh install, from every schema with Live rows.
 */
class SchemaNineMigrationTest {

    private val file: File = Files.createTempFile("schema", ".db").toFile()
    private val schema = AppDatabase.Schema.synchronous()
    private val url get() = "jdbc:sqlite:${file.path}"
    private var migrated: JdbcSqliteDriver? = null

    private val peer = "X'0101010101010101'"
    private val author = "X'04040404040404040404040404040404'"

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

    /** The committed schema 1 file at [version] with [statements], then migrated to 9 by a driver of its own. */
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
            schema.migrate(it, version, 9)
        }
    }

    private val people = listOf(
        "INSERT INTO peer(peer_id, nickname, first_seen, last_seen) VALUES ($peer, 'Alex', 1, 2)",
        "INSERT INTO identity(id, nickname, created_at) VALUES (1, 'Me', 5)",
        "INSERT INTO chat(chat_id, kind, peer_id, unread, last_activity, user_wrote) VALUES " +
            "(1, 'PRIVATE', $peer, 1, 30, 1), (2, 'LIVE', NULL, 0, 40, 0), (3, 'SAVED', NULL, 0, 50, 0)",
    )

    /** The ids do not follow the order of arrival, so a copy that lost it shows. */
    private val rowsOfEight = people + listOf(
        "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, body, status, hops) VALUES " +
            "(${id("B1")}, 1, $peer, 1, 30, 31, 30, 'theirs', 'RECEIVED', 1)",
        "INSERT INTO live_message(message_id, chat_id, sender, sent_at, received_at, sort_key, kind, body, status, reply_to, sender_name) VALUES " +
            "(${id("C9")}, 2, $author, 40, 41, 40, 'TEXT', 'in the area', 'RECEIVED', ${id("C2")}, 'Alex'), " +
            "(${id("C2")}, 2, NULL, 42, NULL, 42, 'TEXT', 'my live', 'SENT', NULL, NULL), " +
            "(${id("C5")}, 2, $author, 43, 43, 43, 'SYSTEM', 'JOINED', 'RECEIVED', NULL, 'Alex'), " +
            "(${id("C1")}, 2, NULL, 44, NULL, 44, 'SYSTEM', 'LEFT', 'SENT', NULL, NULL)",
        "INSERT INTO saved_message(message_id, chat_id, sent_at, sort_key, body) VALUES (${id("E1")}, 3, 50, 50, 'a note')",
    )

    @Test
    fun everyLiveRowStaysInItsOrderAndItsNewColumnsAreUnknown() {
        val db = migrate(8, rowsOfEight)

        assertEquals(
            listOf<String?>(
                "C9|2|04040404040404040404040404040404|40|41|40|TEXT|in the area|RECEIVED|C2|Alex|-|-",
                "C2|2|-|42|-|42|TEXT|my live|SENT|-|-|-|-",
                "C5|2|04040404040404040404040404040404|43|43|43|SYSTEM|JOINED|RECEIVED|-|Alex|-|-",
                "C1|2|-|44|-|44|SYSTEM|LEFT|SENT|-|-|-|-",
            ),
            db.rows(
                "SELECT substr(hex(message_id), 1, 2) || '|' || chat_id || '|' || coalesce(nullif(hex(sender), ''), '-') || '|' || sent_at || '|' || " +
                    "coalesce(received_at, '-') || '|' || sort_key || '|' || kind || '|' || body || '|' || status || '|' || " +
                    "coalesce(nullif(substr(hex(reply_to), 1, 2), ''), '-') || '|' || coalesce(sender_name, '-') || '|' || " +
                    "coalesce(avatar_seed, '-') || '|' || coalesce(hops, '-') FROM live_message ORDER BY rowid",
            ),
        )
    }

    @Test
    fun peersChatsAndTheIdentityKeepTheirDataAndHaveNoAvatarYet() {
        val db = migrate(8, rowsOfEight)

        assertEquals(
            listOf<String?>("0101010101010101|Alex|1|2|-|-"),
            db.rows(
                "SELECT hex(peer_id) || '|' || nickname || '|' || first_seen || '|' || last_seen || '|' || " +
                    "coalesce(announce_seq, '-') || '|' || coalesce(avatar_seed, '-') FROM peer",
            ),
        )
        assertEquals(listOf<String?>("Me|5|-"), db.rows("SELECT nickname || '|' || created_at || '|' || coalesce(avatar_seed, '-') FROM identity"))
        assertEquals(
            listOf<String?>("1PRIVATE1|30|1", "2LIVE0|40|0", "3SAVED0|50|0"),
            db.rows("SELECT chat_id || kind || unread || '|' || last_activity || '|' || user_wrote FROM chat ORDER BY chat_id"),
        )
        assertEquals(listOf<String?>("theirs"), db.rows("SELECT body FROM private_message"))
        assertEquals(listOf<String?>("a note"), db.rows("SELECT body FROM saved_message"))
        assertEquals(emptyList(), db.rows("PRAGMA foreign_key_check"))
    }

    /** A phone that skipped updates: 7.sqm and 8.sqm run in one go, over the old `message` table. */
    @Test
    fun aFileOfSchemaSixOrSevenKeepsItsLiveRows() {
        for (version in 6L..7L) {
            val db = migrate(
                version,
                people + (
                    "INSERT INTO message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, kind, body, status, sender_name) VALUES " +
                        "(${id("B1")}, 1, $peer, 1, 30, 31, 30, 'TEXT', 'theirs', 'RECEIVED', NULL), " +
                        "(${id("C1")}, 2, $author, 0, 40, 41, 40, 'TEXT', 'in the area', 'RECEIVED', 'Alex'), " +
                        "(${id("E1")}, 3, NULL, 0, 50, NULL, 50, 'TEXT', 'a note', 'SAVED', NULL)"
                    ),
            )

            assertEquals(listOf<String?>("theirs"), db.rows("SELECT body FROM private_message"), "schema $version")
            assertEquals(listOf<String?>("in the area|Alex"), db.rows("SELECT body || '|' || sender_name FROM live_message"), "schema $version")
            assertEquals(listOf<String?>("a note"), db.rows("SELECT body FROM saved_message"), "schema $version")
            assertEquals(emptyList(), db.rows("PRAGMA foreign_key_check"), "schema $version")
            assertSameAsFresh(db)
        }
    }

    @Test
    fun theMigratedFileEndsAsAFreshInstall() {
        assertEquals(9, schema.version)
        assertSameAsFresh(migrate(8, rowsOfEight))
    }

    @Test
    fun liveRowsRefuseWhatCannotBe() {
        val fresh = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also { schema.create(it) }
        fresh.use {
            people.forEach { sql -> fresh.execute(null, sql, 0) }
            for (db in listOf(fresh, migrate(8, rowsOfEight))) refusals(db)
        }
    }

    private fun refusals(db: SqlDriver) {
        var n = 0x60
        fun insert(sender: String, status: String, avatar: String, hops: String, chat: Int = 2) = db.execute(
            null,
            "INSERT INTO live_message(message_id, chat_id, sender, sent_at, sort_key, kind, body, status, avatar_seed, hops) VALUES " +
                "(${id((n++).toString(16))}, $chat, $sender, 1, 1, 'TEXT', 'x', '$status', $avatar, $hops)",
            0,
        )
        fun refused(why: String, block: () -> Unit) {
            val e = assertFailsWith<Exception>(why) { block() }
            assertTrue(why in e.message.orEmpty(), e.message)
        }

        insert(author, "RECEIVED", "0", "0")
        insert(author, "RECEIVED", "16777215", "7")
        insert("NULL", "NOT_SENT", "NULL", "NULL")
        refused("hops IS NULL OR sender IS NOT NULL") { insert("NULL", "SENT", "NULL", "1") }
        refused("status <> 'NOT_SENT' OR sender IS NULL") { insert(author, "NOT_SENT", "NULL", "NULL") }
        refused("avatar_seed BETWEEN 0 AND 16777215") { insert(author, "RECEIVED", "-1", "NULL") }
        refused("avatar_seed BETWEEN 0 AND 16777215") { insert(author, "RECEIVED", "16777216", "NULL") }
        refused("status IN") { insert("NULL", "QUEUED", "NULL", "NULL") }
        refused("length(sender) = 16") { insert(peer, "RECEIVED", "NULL", "NULL") }
        refused("FOREIGN KEY") { insert(author, "RECEIVED", "NULL", "NULL", chat = 999) }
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
