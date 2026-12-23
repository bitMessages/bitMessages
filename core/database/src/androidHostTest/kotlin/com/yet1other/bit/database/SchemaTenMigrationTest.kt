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
 * 9 -> 10 (draft ADR-040 amendment 1): the tables of content in parts, with foreign keys on, as the app's drivers do.
 * The number is provisional (see 9.sqm); the test follows the file, not the number.
 */
class SchemaTenMigrationTest {

    private val file: File = Files.createTempFile("schema", ".db").toFile()
    private val schema = AppDatabase.Schema.synchronous()
    private val url get() = "jdbc:sqlite:${file.path}"
    private var migrated: JdbcSqliteDriver? = null

    private val peer = "X'0101010101010101'"
    private val sha = "X'${"AB".repeat(32)}'"

    private fun id(n: String) = "X'${n.padEnd(32, '0')}'"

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

    private val rowsOfNine = listOf(
        "INSERT INTO peer(peer_id, nickname, first_seen, last_seen) VALUES ($peer, 'Alex', 1, 2)",
        "INSERT INTO chat(chat_id, kind, peer_id, unread, last_activity, user_wrote) VALUES (1, 'PRIVATE', $peer, 0, 30, 1)",
        "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, body, status, hops) VALUES " +
            "(${id("B1")}, 1, $peer, 1, 30, 31, 30, 'a text', 'RECEIVED', 1), " +
            "(${id("B2")}, 1, $peer, 2, 32, 33, 32, '', 'RECEIVED', 1)",
    )

    /** The committed schema 1 file at 9 with [rowsOfNine], then migrated to the newest schema. */
    private fun migrate(): JdbcSqliteDriver {
        File("src/commonMain/sqldelight/databases/1.db").copyTo(file, overwrite = true)
        JdbcSqliteDriver(url, Properties()).use { old ->
            schema.migrate(old, 1, 9)
            rowsOfNine.forEach { old.execute(null, it, 0) }
        }
        return JdbcSqliteDriver(url, foreignKeysOn()).also {
            migrated = it
            schema.migrate(it, 9, schema.version)
        }
    }

    @Test
    fun theOldMessagesStayAndHaveNoMedia() {
        val db = migrate()

        assertEquals(listOf<String?>("a text", ""), db.rows("SELECT body FROM private_message ORDER BY sort_key"))
        assertEquals(listOf<String?>("0", "0"), db.rows("SELECT CAST(count(*) AS TEXT) FROM media_message UNION ALL SELECT count(*) FROM media_part"))
        assertEquals(emptyList(), db.rows("PRAGMA foreign_key_check"))
    }

    @Test
    fun deletingAMessageTakesItsMediaAndPartsWithIt() {
        val db = migrate()
        db.execute(null, "INSERT INTO media_message(message_id, mime, size, parts, sha256, codec, duration_ms, waveform, state) VALUES (${id("B2")}, 'audio/opus', 9000, 2, $sha, 2, 1000, X'0102', 'RECEIVING')", 0)
        db.execute(null, "INSERT INTO media_part(message_id, part_index, part_id, data) VALUES (${id("B2")}, 0, ${id("D1")}, X'00')", 0)

        db.execute(null, "DELETE FROM private_message WHERE message_id = ${id("B2")}", 0)

        assertEquals(listOf<String?>("0", "0"), db.rows("SELECT CAST(count(*) AS TEXT) FROM media_message UNION ALL SELECT count(*) FROM media_part"))
        assertEquals(listOf<String?>("a text"), db.rows("SELECT body FROM private_message"))
    }

    @Test
    fun mediaRowsRefuseWhatCannotBe() {
        val db = migrate()
        fun media(message: String, mime: String = "'audio/opus'", size: Int = 100, parts: Int = 1, sha256: String = sha, voice: String = "2, 1000, X'01'", state: String = "'RECEIVING'") =
            db.execute(null, "INSERT INTO media_message(message_id, mime, size, parts, sha256, codec, duration_ms, waveform, state) VALUES ($message, $mime, $size, $parts, $sha256, $voice, $state)", 0)
        fun part(index: Int, data: String) =
            db.execute(null, "INSERT INTO media_part(message_id, part_index, part_id, data) VALUES (${id("B2")}, $index, ${id("D$index")}, $data)", 0)
        fun refused(why: String, block: () -> Unit) {
            val e = assertFailsWith<Exception>(why) { block() }
            assertTrue(why in e.message.orEmpty(), e.message)
        }

        refused("state IN") { media(id("B2"), state = "'DONE'") }
        refused("parts BETWEEN 1 AND 16") { media(id("B2"), parts = 17, size = 17 * 100) }
        refused("size BETWEEN parts AND parts * 8192") { media(id("B2"), size = 8193) }
        refused("length(sha256) = 32") { media(id("B2"), sha256 = "X'AB'") }
        refused("(codec IS NULL) = (duration_ms IS NULL)") { media(id("B2"), voice = "2, NULL, X'01'") }
        refused("FOREIGN KEY") { media(id("F9")) }
        media(id("B2"), mime = "'image/jpeg'", voice = "NULL, NULL, NULL")

        part(0, "X'00'")
        refused("part_index BETWEEN 0 AND 15") { part(16, "X'00'") }
        refused("length(data) BETWEEN 1 AND 8192") { part(1, "X''") }
        refused("length(data) BETWEEN 1 AND 8192") { part(1, "zeroblob(8193)") }
        refused("UNIQUE") { part(0, "X'01'") }
    }
}
