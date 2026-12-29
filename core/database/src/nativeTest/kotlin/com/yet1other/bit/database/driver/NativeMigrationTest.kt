package com.yet1other.bit.database.driver

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import cnames.structs.sqlite3
import co.touchlab.sqliter.sqlite3.SQLITE_OK
import co.touchlab.sqliter.sqlite3.sqlite3_close_v2
import co.touchlab.sqliter.sqlite3.sqlite3_exec
import co.touchlab.sqliter.sqlite3.sqlite3_open
import com.yet1other.bit.database.AppDatabase
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 7, 8, 9 and 11 to the newest schema as the app runs them on Apple: opening the old file migrates it, with foreign keys on. The rows are
 * those of SchemaEightMigrationTest and SchemaNineMigrationTest.
 */
@OptIn(ExperimentalForeignApi::class)
class NativeMigrationTest {

    private val dir = NSTemporaryDirectory() + NSUUID().UUIDString

    @AfterTest
    fun tearDown() {
        NSFileManager.defaultManager.removeItemAtPath(dir, null)
    }

    private fun oldFile(version: Int, sql: String) = memScoped {
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        val db = alloc<CPointerVar<sqlite3>>()
        check(sqlite3_open("$dir/$DATABASE_NAME", db.ptr) == SQLITE_OK)
        unlock(checkNotNull(db.value), testKey())
        check(sqlite3_exec(db.value, "$sql PRAGMA user_version = $version;", null, null, null) == SQLITE_OK)
        sqlite3_close_v2(db.value)
    }

    /** The tables that a migration from 7 on reads or changes. */
    private val common = "CREATE TABLE peer(peer_id BLOB NOT NULL PRIMARY KEY, first_seen INTEGER NOT NULL DEFAULT 1); " +
        "CREATE TABLE identity(id INTEGER NOT NULL PRIMARY KEY); " +
        "CREATE TABLE chat(chat_id INTEGER NOT NULL PRIMARY KEY, kind TEXT NOT NULL, peer_id BLOB UNIQUE REFERENCES peer(peer_id), " +
        "unread INTEGER NOT NULL DEFAULT 0, last_activity INTEGER NOT NULL DEFAULT 1, read_up_to BLOB, user_wrote INTEGER NOT NULL DEFAULT 0, pinned INTEGER NOT NULL DEFAULT 0, " +
        "archived INTEGER NOT NULL DEFAULT 0, muted INTEGER NOT NULL DEFAULT 0); " +
        "CREATE TABLE deleted_message(message_id BLOB NOT NULL, sender BLOB NOT NULL, deleted_at INTEGER NOT NULL, PRIMARY KEY (message_id, sender)); " +
        "CREATE TABLE setting(key TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL); " +
        "CREATE TABLE outbox(message_id BLOB NOT NULL UNIQUE, kind TEXT NOT NULL, attempts INTEGER NOT NULL DEFAULT 0); "

    /** From 8 on. */
    private val savedMessage =
        "CREATE TABLE saved_message(message_id BLOB NOT NULL PRIMARY KEY, chat_id INTEGER NOT NULL REFERENCES chat(chat_id) ON DELETE CASCADE, " +
            "sent_at INTEGER NOT NULL, sort_key INTEGER NOT NULL, body TEXT NOT NULL, reply_to BLOB, forwarded_from TEXT); "

    /** From 10 on. */
    private val media =
        "CREATE TABLE media_message(message_id BLOB NOT NULL PRIMARY KEY REFERENCES private_message(message_id) ON DELETE CASCADE, " +
            "mime TEXT NOT NULL, size INTEGER NOT NULL, parts INTEGER NOT NULL, sha256 BLOB NOT NULL, codec INTEGER, duration_ms INTEGER, " +
            "waveform BLOB, state TEXT NOT NULL, CHECK (state IN ('RECEIVING', 'COMPLETE', 'BROKEN'))); " +
            "CREATE TABLE media_part(message_id BLOB NOT NULL REFERENCES media_message(message_id) ON DELETE CASCADE, part_index INTEGER NOT NULL, " +
            "part_id BLOB NOT NULL, data BLOB NOT NULL, PRIMARY KEY (message_id, part_index)); "

    private fun schemaSeven(rows: String) = oldFile(
        version = 7,
        common +
            "CREATE TABLE message(message_id BLOB NOT NULL PRIMARY KEY, chat_id INTEGER NOT NULL REFERENCES chat(chat_id), sender BLOB, " +
            "sender_seq INTEGER NOT NULL, sent_at INTEGER NOT NULL, received_at INTEGER, sort_key INTEGER NOT NULL, kind TEXT NOT NULL, " +
            "body TEXT NOT NULL, status TEXT NOT NULL, delivered_at INTEGER, hops INTEGER, reply_to BLOB, read_at INTEGER, sender_name TEXT); " +
            "CREATE INDEX message_chat_sort ON message(chat_id, sort_key); $rows",
    )

    private fun schemaEight(rows: String) = oldFile(
        version = 8,
        common + savedMessage +
            "CREATE TABLE private_message(message_id BLOB NOT NULL PRIMARY KEY, chat_id INTEGER NOT NULL REFERENCES chat(chat_id), " +
            "sender BLOB, sender_seq INTEGER NOT NULL DEFAULT 1, sort_key INTEGER NOT NULL DEFAULT 1); " +
            "CREATE TABLE live_message(message_id BLOB NOT NULL PRIMARY KEY, " +
            "chat_id INTEGER NOT NULL REFERENCES chat(chat_id) ON DELETE CASCADE, sender BLOB, sent_at INTEGER NOT NULL, " +
            "received_at INTEGER, sort_key INTEGER NOT NULL, kind TEXT NOT NULL, body TEXT NOT NULL, status TEXT NOT NULL, " +
            "reply_to BLOB, sender_name TEXT, CHECK (kind IN ('TEXT', 'SYSTEM')), CHECK (status IN ('SENT', 'RECEIVED')), " +
            "CHECK (sender IS NULL OR length(sender) = 16)); " +
            "CREATE INDEX live_message_chat_sort ON live_message(chat_id, sort_key); $rows",
    )

    private fun SqlDriver.rows(sql: String): List<String?> = executeQuery(
        null,
        sql,
        { c -> QueryResult.Value(buildList { while (c.next().value) add(c.getString(0)) }) },
        0,
    ).value

    @Test
    fun opening_a_schema_seven_file_splits_its_messages_and_keeps_the_order_of_arrival() {
        schemaSeven(
            "INSERT INTO peer(peer_id) VALUES (X'0101010101010101'); " +
                "INSERT INTO chat(chat_id, kind, peer_id) VALUES (1, 'PRIVATE', X'0101010101010101'), (2, 'LIVE', NULL), (3, 'SAVED', NULL); " +
                "INSERT INTO message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, kind, body, status) VALUES " +
                "(X'B1', 1, X'0101010101010101', 2, 100, 100, 100, 'TEXT', 'came first', 'RECEIVED'), " +
                "(X'B2', 1, X'0101010101010101', 1, 50, 101, 50, 'TEXT', 'came second', 'RECEIVED'), " +
                "(X'C1', 2, NULL, 0, 1, NULL, 1, 'SYSTEM', 'LEFT', 'SENT'), (X'E1', 3, NULL, 0, 1, NULL, 1, 'TEXT', 'a note', 'SAVED'), " +
                "(X'F1', 999, NULL, 0, 1, NULL, 1, 'TEXT', 'orphan', 'SENT');",
        )

        val driver = nativeDriver(dir, testKey())
        assertEquals(listOf<String?>("came first", "came second"), driver.rows("SELECT body FROM private_message ORDER BY rowid"))
        assertEquals(listOf<String?>("LEFT"), driver.rows("SELECT body FROM live_message"))
        assertEquals(listOf<String?>("1"), driver.rows("SELECT CAST(touched AS TEXT) FROM chat WHERE kind = 'PRIVATE'"), "it has messages")
        assertEquals(listOf<String?>("a note"), driver.rows("SELECT body FROM saved_message"))
        assertEquals(emptyList(), driver.rows("SELECT name FROM sqlite_master WHERE name = 'message'"))
        assertEquals(listOf<String?>("1"), driver.rows("SELECT CAST(foreign_keys AS TEXT) FROM pragma_foreign_keys"))
        driver.close()
    }

    @Test
    fun opening_a_schema_eight_file_copies_its_live_rows_in_order_and_takes_the_new_ones() {
        val author = "X'04040404040404040404040404040404'"
        schemaEight(
            "INSERT INTO peer(peer_id) VALUES (X'0101010101010101'); INSERT INTO chat(chat_id, kind, peer_id) VALUES (1, 'PRIVATE', X'0101010101010101'), (2, 'LIVE', NULL); " +
                "INSERT INTO live_message(message_id, chat_id, sender, sent_at, sort_key, kind, body, status, sender_name) VALUES " +
                "(X'C9', 2, $author, 1, 1, 'TEXT', 'theirs', 'RECEIVED', 'Alex'), (X'C2', 2, NULL, 2, 2, 'TEXT', 'mine', 'SENT', NULL);",
        )

        val driver = nativeDriver(dir, testKey())

        assertEquals(
            listOf<String?>("theirs|Alex|-|-", "mine|-|-|-"),
            driver.rows(
                "SELECT body || '|' || coalesce(sender_name, '-') || '|' || coalesce(avatar_seed, '-') || '|' || coalesce(hops, '-') " +
                    "FROM live_message ORDER BY rowid",
            ),
        )
        assertEquals(listOf<String?>("1"), driver.rows("SELECT CAST(count(*) AS TEXT) FROM peer WHERE announce_seq IS NULL AND avatar_seed IS NULL"))
        assertEquals(listOf<String?>("0"), driver.rows("SELECT CAST(touched AS TEXT) FROM chat WHERE kind = 'PRIVATE'"), "nothing happened in it")
        assertEquals(emptyList(), driver.rows("SELECT \"table\" FROM pragma_foreign_key_check"))
        driver.execute(
            null,
            "INSERT INTO live_message(message_id, chat_id, sent_at, sort_key, kind, body, status) VALUES (X'C3', 2, 3, 3, 'TEXT', 'nobody', 'NOT_SENT')",
            0,
        )
        assertEquals(listOf<String?>(AppDatabase.Schema.version.toString()), driver.rows("SELECT CAST(user_version AS TEXT) FROM pragma_user_version"))
        driver.close()
    }

    /** What both test phones do: 9 -> 10 (voice notes) -> 11 (`chat.touched`) -> on to the newest at one start. */
    @Test
    fun opening_a_schema_nine_file_keeps_its_chats_and_marks_those_with_something_in_them() {
        oldFile(
            version = 9,
            common + savedMessage +
                "CREATE TABLE private_message(message_id BLOB NOT NULL PRIMARY KEY, chat_id INTEGER NOT NULL REFERENCES chat(chat_id), " +
                "sender BLOB, sender_seq INTEGER NOT NULL DEFAULT 1, sort_key INTEGER NOT NULL DEFAULT 1, body TEXT NOT NULL); " +
                "INSERT INTO peer(peer_id) VALUES (X'01'), (X'02'), (X'03'), (X'04'), (X'05'), (X'06'); " +
                "INSERT INTO chat(chat_id, kind, peer_id, unread, pinned, archived, muted) VALUES (1, 'PRIVATE', X'01', 0, 0, 0, 0), " +
                "(2, 'PRIVATE', X'02', 3, 0, 0, 0), (3, 'PRIVATE', X'03', 0, 1, 0, 0), (4, 'PRIVATE', X'04', 0, 0, 1, 0), " +
                "(5, 'PRIVATE', X'05', 0, 0, 0, 1), (6, 'PRIVATE', X'06', 1, 0, 0, 0); " +
                "INSERT INTO private_message(message_id, chat_id, sender, body) VALUES (X'B5', 6, X'06', 'read'), (X'B6', 6, X'06', 'a text');",
        )

        val driver = nativeDriver(dir, testKey())

        assertEquals(
            listOf<String?>("1|0|000|0", "2|0|000|1", "3|0|100|1", "4|0|010|1", "5|0|001|1", "6|0|000|1"),
            driver.rows("SELECT chat_id || '|' || unread || '|' || pinned || archived || muted || '|' || touched FROM chat ORDER BY chat_id"),
        )
        assertEquals(listOf<String?>("read|0", "a text|1"), driver.rows("SELECT body || '|' || unread FROM private_message ORDER BY rowid"))
        assertEquals(listOf<String?>("31"), driver.rows("SELECT value FROM setting WHERE key = 'stranger_sweep_wait'"))
        assertEquals(listOf<String?>("0"), driver.rows("SELECT CAST(count(*) AS TEXT) FROM media_message"))
        assertEquals(emptyList(), driver.rows("SELECT \"table\" FROM pragma_foreign_key_check"))
        assertEquals(listOf<String?>(AppDatabase.Schema.version.toString()), driver.rows("SELECT CAST(user_version AS TEXT) FROM pragma_user_version"))
        driver.close()
    }

    /** 11 -> 12 (ADR-052 amendment 1): the notes, their quotes and the wipe switch stay, and Saved takes a voice note. */
    @Test
    fun opening_a_schema_eleven_file_keeps_its_saved_notes_and_takes_a_voice_note() {
        oldFile(
            version = 11,
            common +
                "ALTER TABLE chat ADD COLUMN touched INTEGER NOT NULL DEFAULT 0; " +
                "CREATE TABLE private_message(message_id BLOB NOT NULL PRIMARY KEY, chat_id INTEGER NOT NULL REFERENCES chat(chat_id), " +
                "sender BLOB, sender_seq INTEGER NOT NULL DEFAULT 1, sort_key INTEGER NOT NULL DEFAULT 1, body TEXT NOT NULL); " +
                savedMessage + media +
                "INSERT INTO peer(peer_id) VALUES (X'01'); " +
                "INSERT INTO chat(chat_id, kind, peer_id, touched) VALUES (1, 'PRIVATE', X'01', 1), (2, 'SAVED', NULL, 0); " +
                "INSERT INTO private_message(message_id, chat_id, body) VALUES (X'B1', 1, 'theirs'); " +
                "INSERT INTO media_message VALUES (X'B1', 'audio/opus', 3, 1, zeroblob(32), 2, 40, X'01', 'COMPLETE'); " +
                "INSERT INTO media_part VALUES (X'B1', 0, X'B9', X'020102'); " +
                "INSERT INTO saved_message VALUES (X'C1', 2, 40, 40, 'a note', NULL, NULL), (X'C2', 2, 41, 41, 'an answer', X'C1', 'Alex'); " +
                "INSERT INTO setting(key, value) VALUES ('saved_erase_on_wipe', 'off');",
        )

        val driver = nativeDriver(dir, testKey())

        assertEquals(
            listOf<String?>("C1|2|40|40|a note||-", "C2|2|41|41|an answer|C1|Alex"),
            driver.rows(
                "SELECT hex(message_id) || '|' || chat_id || '|' || sent_at || '|' || sort_key || '|' || body || '|' || " +
                    "hex(reply_to) || '|' || coalesce(forwarded_from, '-') FROM saved_message ORDER BY sort_key",
            ),
        )
        assertEquals(listOf<String?>("theirs"), driver.rows("SELECT body FROM private_message"))
        assertEquals(listOf<String?>("40|020102"), driver.rows("SELECT duration_ms || '|' || hex(data) FROM media_message JOIN media_part USING (message_id)"))
        driver.execute(null, "INSERT INTO media_photo(message_id, width, height, blurhash) VALUES (X'B1', 1, 1, 'LEHV6n')", 0)
        driver.execute(null, "INSERT INTO saved_photo(message_id, width, height, blurhash, data) VALUES (X'C1', 1, 1, 'LEHV6n', X'FF')", 0)
        driver.execute(
            null,
            "INSERT INTO file_message(message_id, name, size, sha256, file_key, chunk_size, offer, expires_at, state, stored_name, stored_key) " +
                "VALUES (X'B1', 'a.pdf', 3, zeroblob(32), zeroblob(32), 1024, 1, 9, 'COMPLETE', 's1', zeroblob(32))",
            0,
        )
        driver.execute(null, "INSERT INTO saved_file(message_id, name, size, stored_name, stored_key) VALUES (X'C2', 'b.pdf', 3, 's2', zeroblob(32))", 0)
        driver.execute(null, "INSERT INTO chat_draft(chat_id, body, written_at) VALUES (1, 'unsent', 1)", 0)
        assertEquals(listOf<String?>("1"), driver.rows("SELECT CAST(count(*) AS TEXT) FROM chat_draft"))
        assertEquals(listOf<String?>("off"), driver.rows("SELECT value FROM setting WHERE key = 'saved_erase_on_wipe'"))
        assertEquals(listOf<String?>("0"), driver.rows("SELECT CAST(count(*) AS TEXT) FROM saved_voice"))
        driver.execute(null, "INSERT INTO saved_voice(message_id, codec, duration_ms, waveform, data) VALUES (X'C2', 2, 1000, X'01', X'0107')", 0)
        driver.execute(null, "DELETE FROM saved_message WHERE message_id = X'C2'", 0)
        assertEquals(listOf<String?>("0"), driver.rows("SELECT CAST(count(*) AS TEXT) FROM saved_voice"), "the audio goes with its note")
        assertEquals(listOf<String?>("s2"), driver.rows("SELECT stored_name FROM file_left"), "the stored file of a deleted row is told")
        assertEquals(emptyList(), driver.rows("SELECT \"table\" FROM pragma_foreign_key_check"))
        assertEquals(listOf<String?>(AppDatabase.Schema.version.toString()), driver.rows("SELECT CAST(user_version AS TEXT) FROM pragma_user_version"))
        driver.close()
    }
}
