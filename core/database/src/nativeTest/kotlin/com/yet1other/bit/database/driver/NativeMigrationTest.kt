package com.yet1other.bit.database.driver

import app.cash.sqldelight.db.QueryResult
import cnames.structs.sqlite3
import co.touchlab.sqliter.sqlite3.SQLITE_OK
import co.touchlab.sqliter.sqlite3.sqlite3_close_v2
import co.touchlab.sqliter.sqlite3.sqlite3_exec
import co.touchlab.sqliter.sqlite3.sqlite3_open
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

/** 7 -> 8 as the app runs it on Apple: opening the old file migrates it, with foreign keys on. The rows are SchemaEightMigrationTest's. */
@OptIn(ExperimentalForeignApi::class)
class NativeMigrationTest {

    private val dir = NSTemporaryDirectory() + NSUUID().UUIDString

    @AfterTest
    fun tearDown() {
        NSFileManager.defaultManager.removeItemAtPath(dir, null)
    }

    /** The tables of schema 7 that the migration reads. */
    private fun schemaSeven(rows: String) = memScoped {
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        val db = alloc<CPointerVar<sqlite3>>()
        check(sqlite3_open("$dir/$DATABASE_NAME", db.ptr) == SQLITE_OK)
        val sql = "CREATE TABLE peer(peer_id BLOB NOT NULL PRIMARY KEY); " +
            "CREATE TABLE chat(chat_id INTEGER NOT NULL PRIMARY KEY, kind TEXT NOT NULL, peer_id BLOB UNIQUE REFERENCES peer(peer_id)); " +
            "CREATE TABLE message(message_id BLOB NOT NULL PRIMARY KEY, chat_id INTEGER NOT NULL REFERENCES chat(chat_id), sender BLOB, " +
            "sender_seq INTEGER NOT NULL, sent_at INTEGER NOT NULL, received_at INTEGER, sort_key INTEGER NOT NULL, kind TEXT NOT NULL, " +
            "body TEXT NOT NULL, status TEXT NOT NULL, delivered_at INTEGER, hops INTEGER, reply_to BLOB, read_at INTEGER, sender_name TEXT); " +
            "CREATE INDEX message_chat_sort ON message(chat_id, sort_key); $rows PRAGMA user_version = 7;"
        check(sqlite3_exec(db.value, sql, null, null, null) == SQLITE_OK)
        sqlite3_close_v2(db.value)
    }

    @Test
    fun opening_a_schema_seven_file_splits_its_messages_and_keeps_the_order_of_arrival() {
        schemaSeven(
            "INSERT INTO peer VALUES (X'0101010101010101'); " +
                "INSERT INTO chat VALUES (1, 'PRIVATE', X'0101010101010101'), (2, 'LIVE', NULL), (3, 'SAVED', NULL); " +
                "INSERT INTO message(message_id, chat_id, sender, sender_seq, sent_at, received_at, sort_key, kind, body, status) VALUES " +
                "(X'B1', 1, X'0101010101010101', 2, 100, 100, 100, 'TEXT', 'came first', 'RECEIVED'), " +
                "(X'B2', 1, X'0101010101010101', 1, 50, 101, 50, 'TEXT', 'came second', 'RECEIVED'), " +
                "(X'C1', 2, NULL, 0, 1, NULL, 1, 'SYSTEM', 'LEFT', 'SENT'), (X'E1', 3, NULL, 0, 1, NULL, 1, 'TEXT', 'a note', 'SAVED'), " +
                "(X'F1', 999, NULL, 0, 1, NULL, 1, 'TEXT', 'orphan', 'SENT');",
        )

        val driver = nativeDriver(dir)
        fun rows(sql: String): List<String?> = driver.executeQuery(
            null,
            sql,
            { c -> QueryResult.Value(buildList { while (c.next().value) add(c.getString(0)) }) },
            0,
        ).value

        assertEquals(listOf<String?>("came first", "came second"), rows("SELECT body FROM private_message ORDER BY rowid"))
        assertEquals(listOf<String?>("LEFT"), rows("SELECT body FROM live_message"))
        assertEquals(listOf<String?>("a note"), rows("SELECT body FROM saved_message"))
        assertEquals(emptyList(), rows("SELECT name FROM sqlite_master WHERE name = 'message'"))
        assertEquals(listOf<String?>("1"), rows("SELECT CAST(foreign_keys AS TEXT) FROM pragma_foreign_keys"))
        driver.close()
    }
}
