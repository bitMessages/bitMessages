package com.yet1other.bit.database

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * What the tables refuse by themselves, and what goes with a row, whatever code writes to them. Foreign keys are on, as
 * in the app's drivers.
 */
class SchemaRulesTest {

    private val peer = "X'0101010101010101'"
    private val author = "X'${"01".repeat(16)}'"
    private val hash = "zeroblob(32)"

    /** Chat 1 with a peer, 2 Saved, 3 Live. B1 theirs, B2 and B4 mine; C1 and C2 notes. */
    private val db =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also { db ->
            AppDatabase.Schema.synchronous().create(db)
            listOf(
                    "INSERT INTO peer(peer_id, nickname, last_seen) VALUES ($peer, 'Alex', 2)",
                    "INSERT INTO chat(chat_id, kind, peer_id, last_activity) VALUES (1, 'PRIVATE', $peer, 30), (2, 'SAVED', NULL, 50), (3, 'LIVE', NULL, 1)",
                    "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, sort_key, body, status) VALUES " +
                        "(X'B1', 1, $peer, 1, 30, 30, 'theirs', 'RECEIVED'), (X'B2', 1, NULL, 1, 31, 31, 'mine', 'QUEUED'), (X'B4', 1, NULL, 2, 32, 32, '', 'SENT')",
                    "INSERT INTO saved_message(message_id, chat_id, sent_at, sort_key, body) VALUES (X'C1', 2, 40, 40, 'a note'), (X'C2', 2, 41, 41, '')",
                )
                .forEach { db.execute(null, it, 0) }
        }

    @AfterTest fun tearDown() = db.close()

    private fun run(sql: String) = db.execute(null, sql, 0)

    /** The one column of [sql]. */
    private fun rows(sql: String): List<String?> =
        db.executeQuery(
                null,
                sql,
                { cursor -> QueryResult.Value(buildList { while (cursor.next().value) add(cursor.getString(0)) }) },
                0,
            )
            .value

    private fun count(table: String) = rows("SELECT CAST(count(*) AS TEXT) FROM $table").single()?.toInt()

    private fun refused(why: String, what: String = why, insert: () -> Any) {
        val e = assertFailsWith<Exception>(what) { insert() }
        assertTrue(why in e.message.orEmpty(), "$what: ${e.message}")
    }

    @Test
    fun aPeerHasEightBytesAndBothKeysOrNone() {
        fun insert(id: String, noise: String, signing: String) =
            run("INSERT INTO peer(peer_id, noise_key, signing_key, last_seen) VALUES ($id, $noise, $signing, 1)")
        refused("length(peer_id) = 8") { insert("zeroblob(7)", "NULL", "NULL") }
        refused("(noise_key IS NULL) = (signing_key IS NULL)", "no signing key") { insert("zeroblob(8)", hash, "NULL") }
        refused("(noise_key IS NULL) = (signing_key IS NULL)", "no noise key") { insert("zeroblob(8)", "NULL", hash) }
        insert("zeroblob(8)", "NULL", "NULL")
        insert("X'0202020202020202'", hash, hash)
        refused("(noise_key IS NULL) = (signing_key IS NULL)", "one goes") {
            run("UPDATE peer SET signing_key = NULL WHERE noise_key IS NOT NULL")
        }
    }

    @Test
    fun onlyAPrivateChatHasAPeer() {
        run("INSERT INTO peer(peer_id, last_seen) VALUES (zeroblob(8), 1)")
        refused("(kind = 'PRIVATE') = (peer_id IS NOT NULL)", "nobody") {
            run("INSERT INTO chat(kind, peer_id, last_activity) VALUES ('PRIVATE', NULL, 1)")
        }
        refused("(kind = 'PRIVATE') = (peer_id IS NOT NULL)", "a group") {
            run("INSERT INTO chat(kind, peer_id, last_activity) VALUES ('GROUP', zeroblob(8), 1)")
        }
        refused("FOREIGN KEY", "an unknown peer") {
            run("INSERT INTO chat(kind, peer_id, last_activity) VALUES ('PRIVATE', X'0909090909090909', 1)")
        }
        run("INSERT INTO chat(kind, peer_id, last_activity) VALUES ('PRIVATE', zeroblob(8), 1)")
    }

    @Test
    fun savedAndLiveAreThereOnceAndGroupsAsOftenAsYouLike() {
        fun insert(kind: String) = run("INSERT INTO chat(kind, peer_id, last_activity) VALUES ('$kind', NULL, 1)")
        refused("UNIQUE", "Saved") { insert("SAVED") }
        refused("UNIQUE", "Live") { insert("LIVE") }
        insert("GROUP")
        insert("GROUP")
    }

    @Test
    fun aPrivateMessageHasTheStatusOfItsSide() {
        val columns =
            "INSERT INTO private_message(message_id, chat_id, sender, sender_seq, sent_at, sort_key, body, status) VALUES "
        refused("CHECK", "a fingerprint as the sender") {
            run(columns + "(X'91', 1, $author, 1, 1, 1, 'x', 'RECEIVED')")
        }
        refused("CHECK", "mine, received") { run(columns + "(X'92', 1, NULL, 1, 1, 1, 'x', 'RECEIVED')") }
        refused("CHECK", "theirs, sent") { run(columns + "(X'93', 1, $peer, 1, 1, 1, 'x', 'SENT')") }
        refused("FOREIGN KEY", "no chat") { run(columns + "(X'94', 999, NULL, 1, 1, 1, 'x', 'SENT')") }
    }

    @Test
    fun anEventHasItsChatAndGoesWithIt() {
        val columns = "INSERT INTO private_event(event_id, chat_id, kind, at, seconds, outcome) VALUES "
        refused("length(event_id) = 16") { run(columns + "(X'D1', 1, 'CALL_IN', 1, 0, 'ENDED')") }
        refused("FOREIGN KEY", "no chat") { run(columns + "(zeroblob(16), 999, 'CALL_IN', 1, 0, 'ENDED')") }
        run(columns + "(zeroblob(16), 1, 'CALL_IN', 1, 0, 'ENDED')")
        run("DELETE FROM private_message WHERE chat_id = 1")
        run("DELETE FROM chat WHERE chat_id = 1")
        assertEquals(0, count("private_event"))
    }

    @Test
    fun aChatTakesItsMessagesWithIt() {
        run("DELETE FROM chat WHERE chat_id = 2")

        assertEquals(0, count("saved_message"))
        assertEquals(3, count("private_message"))
    }

    @Test
    fun aLiveRowIsYoursOrOfAnAuthor() {
        var n = 0x60
        fun insert(sender: String, status: String, avatar: String, hops: String, chat: Int = 3) =
            run(
                "INSERT INTO live_message(message_id, chat_id, sender, sent_at, sort_key, kind, body, status, avatar_seed, hops) VALUES " +
                    "(X'${(n++).toString(16)}', $chat, $sender, 1, 1, 'TEXT', 'x', '$status', $avatar, $hops)",
            )
        insert(author, "RECEIVED", "0", "0")
        insert(author, "RECEIVED", "16777215", "7")
        insert("NULL", "NOT_SENT", "NULL", "NULL")
        refused("hops IS NULL OR sender IS NOT NULL") { insert("NULL", "SENT", "NULL", "1") }
        refused("status <> 'NOT_SENT' OR sender IS NULL") { insert(author, "NOT_SENT", "NULL", "NULL") }
        refused("avatar_seed BETWEEN 0 AND 16777215") { insert(author, "RECEIVED", "-1", "NULL") }
        refused("avatar_seed BETWEEN 0 AND 16777215") { insert(author, "RECEIVED", "16777216", "NULL") }
        refused("length(sender) = 16") { insert(peer, "RECEIVED", "NULL", "NULL") }
        refused("FOREIGN KEY") { insert(author, "RECEIVED", "NULL", "NULL", chat = 999) }
    }

    @Test
    fun aBlockNamesAPeer() {
        fun block(peer: String, fingerprint: String = "NULL") =
            run("INSERT INTO blocked_peer(peer_id, fingerprint, nickname, since) VALUES ($peer, $fingerprint, NULL, 1)")
        refused("CHECK", "a short id") { block("zeroblob(7)") }
        refused("NOT NULL", "no id") { block("NULL") }
        refused("CHECK", "a whole fingerprint") { block("zeroblob(8)", hash) }
        block("zeroblob(8)", "zeroblob(16)")
        refused("UNIQUE", "twice") { block("zeroblob(8)") }
    }

    @Test
    fun aDraftHasATextOrAPlaceAndGoesWithItsChat() {
        fun insert(chat: Int, values: String) =
            run(
                "INSERT INTO chat_draft(chat_id, body, reply_to, written_at, place, place_offset) VALUES ($chat, $values)",
            )
        refused("FOREIGN KEY", "no chat") { insert(9, "'a', NULL, 1, NULL, NULL") }
        refused("CHECK", "no time") { insert(1, "'a', NULL, NULL, NULL, NULL") }
        refused("CHECK", "a quote alone") { insert(1, "NULL, X'B1', NULL, X'B1', 0") }
        refused("CHECK", "no offset") { insert(1, "'a', NULL, 1, X'B1', NULL") }
        refused("CHECK", "nothing") { insert(1, "NULL, NULL, NULL, NULL, NULL") }

        insert(1, "'a', X'B1', 1, NULL, NULL")
        insert(2, "NULL, NULL, NULL, X'C1', 7")
        insert(3, "'', X'D1', 1, X'D1', 0")
        run("DELETE FROM chat WHERE chat_id = 3")
        assertEquals(listOf<String?>("1", "2"), rows("SELECT CAST(chat_id AS TEXT) FROM chat_draft ORDER BY chat_id"))
    }

    private fun media(
        message: String = "X'B2'",
        mime: String = "'audio/opus'",
        size: Int = 100,
        parts: Int = 1,
        sha256: String = hash,
        voice: String = "2, 1000, X'01'",
        state: String = "'RECEIVING'",
    ) =
        run(
            "INSERT INTO media_message(message_id, mime, size, parts, sha256, codec, duration_ms, waveform, state) " +
                "VALUES ($message, $mime, $size, $parts, $sha256, $voice, $state)",
        )

    private fun part(index: Int, data: String) =
        run("INSERT INTO media_part(message_id, part_index, part_id, data) VALUES (X'B2', $index, X'D$index', $data)")

    @Test
    fun mediaFitsItsPartsAndGoesWithItsMessage() {
        refused("parts BETWEEN 1 AND 16") { media(parts = 17, size = 17 * 100) }
        refused("size BETWEEN parts AND parts * 8192") { media(size = 8193) }
        refused("length(sha256) = 32") { media(sha256 = "X'AB'") }
        refused("(codec IS NULL) = (duration_ms IS NULL)") { media(voice = "2, NULL, X'01'") }
        refused("FOREIGN KEY") { media(message = "X'F9'") }
        media(mime = "'image/jpeg'", voice = "NULL, NULL, NULL")

        part(0, "X'00'")
        refused("part_index BETWEEN 0 AND 15") {
            run("INSERT INTO media_part(message_id, part_index, part_id, data) VALUES (X'B2', 16, X'DD', X'00')")
        }
        refused("length(data) BETWEEN 1 AND 8192") { part(1, "X''") }
        refused("length(data) BETWEEN 1 AND 8192") { part(1, "zeroblob(8193)") }
        refused("UNIQUE") { part(0, "X'01'") }

        run("DELETE FROM private_message WHERE message_id = X'B2'")
        assertEquals(listOf<Int?>(0, 0), listOf(count("media_message"), count("media_part")))
        assertEquals(2, count("private_message"))
    }

    @Test
    fun aPhotoHasItsShapeAndAWholePlaceInItsAlbumAndGoesWithItsMessage() {
        media(mime = "'image/jpeg'", voice = "NULL, NULL, NULL")
        fun photo(values: String) =
            run(
                "INSERT INTO media_photo(message_id, width, height, blurhash, album_id, album_index, album_count) VALUES (X'B2', $values)",
            )
        fun saved(values: String) =
            run(
                "INSERT INTO saved_photo(message_id, width, height, blurhash, album_id, album_index, album_count, data) VALUES (X'C1', $values)",
            )
        val places = listOf("NULL, 0, 1", "1, NULL, 1", "1, 0, NULL", "1, 1, 1", "1, -1, 2", "1, 0, 0", "1, 0, 11")
        for (bad in
            places.map { "1, 1, 'h', $it" } + listOf("0, 1, 'h', NULL, NULL, NULL", "1, 4097, 'h', NULL, NULL, NULL")) {
            refused("CHECK", bad) { photo(bad) }
            refused("CHECK", bad) { saved("$bad, X'FF'") }
        }
        for (bad in listOf("X''", "zeroblob(131073)")) refused("CHECK", bad) {
            saved("1, 1, 'h', NULL, NULL, NULL, $bad")
        }
        photo("4096, 1, 'h', -1, 9, 10")
        saved("4096, 1, 'h', NULL, NULL, NULL, zeroblob(131072)")

        run("DELETE FROM saved_message")
        run("DELETE FROM private_message")
        assertEquals(listOf<Int?>(0, 0), listOf(count("saved_photo"), count("media_photo")))
    }

    @Test
    fun aSavedVoiceNoteIsOfOneMinuteAtMostAndGoesWithItsRow() {
        fun voice(
            message: String = "X'C2'",
            duration: String = "1000",
            waveform: String = "X'0102'",
            data: String = "X'0300AABB'",
        ) =
            run(
                "INSERT INTO saved_voice(message_id, codec, duration_ms, waveform, data) VALUES ($message, 2, $duration, $waveform, $data)",
            )
        refused("FOREIGN KEY", "a private message") { voice(message = "X'B1'") }
        refused("duration_ms BETWEEN 1 AND 60000") { voice(duration = "0") }
        refused("duration_ms BETWEEN 1 AND 60000") { voice(duration = "60001") }
        refused("length(waveform) BETWEEN 1 AND 64") { voice(waveform = "X''") }
        refused("length(waveform) BETWEEN 1 AND 64") { voice(waveform = "zeroblob(65)") }
        refused("length(data) BETWEEN 1 AND 95232") { voice(data = "X''") }
        refused("length(data) BETWEEN 1 AND 95232") { voice(data = "zeroblob(95233)") }
        voice(duration = "60000", waveform = "zeroblob(64)", data = "zeroblob(95232)")
        refused("UNIQUE") { voice() }
        voice(message = "X'C1'")

        run("DELETE FROM saved_message WHERE message_id = X'C1'")
        assertEquals(1, count("saved_voice"))
        run("DELETE FROM chat WHERE chat_id = 2")
        assertEquals(0, count("saved_voice"))
    }

    private fun file(
        message: String = "X'B1'",
        name: String = "'a.pdf'",
        size: Int = 3,
        sha256: String = hash,
        key: String = "zeroblob(32)",
        chunk: Int = 1024,
        state: String = "OFFERED",
        next: Int = 0,
        stored: String = "'s1', zeroblob(32)",
    ) =
        run(
            "INSERT INTO file_message(message_id, name, size, sha256, file_key, chunk_size, offer, expires_at, state, next_chunk, stored_name, stored_key) " +
                "VALUES ($message, $name, $size, $sha256, $key, $chunk, 1, 9, '$state', $next, $stored)",
        )

    /**
     * "Removed from this phone" (REMOVED, ADR-063): the message, the shape of its photo and the offer stay, the content
     * goes.
     */
    @Test
    fun aRemovedContentLeavesTheRestOfItsMessage() {
        media(mime = "'image/jpeg'", voice = "NULL, NULL, NULL", state = "'COMPLETE'")
        run("INSERT INTO media_photo(message_id, width, height, blurhash) VALUES (X'B2', 1, 1, 'h')")
        part(0, "X'00'")
        file(state = "COMPLETE")

        run("UPDATE media_message SET state = 'REMOVED'")
        run("DELETE FROM media_part")
        run("UPDATE file_message SET state = 'REMOVED', stored_name = NULL, stored_key = NULL")

        assertEquals(
            listOf<Int?>(1, 1, 1, 0),
            listOf("media_message", "media_photo", "file_message", "media_part").map(::count),
        )
        assertEquals(
            listOf<String?>("s1"),
            rows("SELECT stored_name FROM file_left"),
            "the file on the disk is deleted from this list",
        )
        refused("state <> 'COMPLETE'", "whole without a file") { run("UPDATE file_message SET state = 'COMPLETE'") }
    }

    private fun savedFile(
        message: String = "X'C1'",
        name: String = "'a.pdf'",
        size: Int = 3,
        stored: String = "'s2', zeroblob(32)",
    ) =
        run(
            "INSERT INTO saved_file(message_id, name, size, stored_name, stored_key) VALUES ($message, $name, $size, $stored)",
        )

    @Test
    fun aRowThatIsNoWholeFileIsRefused() {
        refused("CHECK", "no name") { file(name = "''") }
        refused("CHECK", "empty") { file(size = 0) }
        refused("CHECK", "a short hash") { file(sha256 = "zeroblob(31)") }
        refused("CHECK", "a long key") { file(key = "zeroblob(33)") }
        refused("CHECK", "no chunk size") { file(chunk = 0) }
        refused("CHECK", "a chunk before the first") { file(next = -1) }
        refused("CHECK", "a stored file without its key") { file(stored = "'s1', NULL") }
        refused("CHECK", "a key without its file") { file(stored = "NULL, zeroblob(32)") }
        refused("CHECK", "a short stored key") { file(stored = "'s1', zeroblob(31)") }
        refused("CHECK", "whole, but not here") { file(state = "COMPLETE", stored = "NULL, NULL") }
        refused("FOREIGN KEY", "no message") { file(message = "X'FF'") }
        refused("FOREIGN KEY", "a Saved row") { file(message = "X'C1'") }
        refused("CHECK", "no name") { savedFile(name = "''") }
        refused("CHECK", "empty") { savedFile(size = 0) }
        refused("CHECK", "a short key") { savedFile(stored = "'s2', zeroblob(31)") }
        refused("CHECK", "a stored file without its key") { savedFile(stored = "'s2', NULL") }
        refused("CHECK", "a key without its file") { savedFile(stored = "NULL, zeroblob(32)") }
        refused("FOREIGN KEY", "a private message") { savedFile(message = "X'B1'") }
        file()
        savedFile()
        refused("UNIQUE", "one stored file for two") { file(message = "X'B2'") }
        refused("UNIQUE", "one stored file for two") { savedFile(message = "X'C2'") }
    }

    @Test
    fun aRowThatGoesOrLetsGoLeavesTheNameOfItsStoredFile() {
        fun left() = rows("SELECT stored_name FROM file_left ORDER BY stored_name")
        file()
        file(message = "X'B2'", stored = "NULL, NULL")
        file(message = "X'B4'", stored = "'s4', zeroblob(32)")
        savedFile()
        run("UPDATE file_message SET state = 'CANCELLED', stored_name = stored_name WHERE message_id = X'B4'")
        assertEquals(emptyList(), left(), "it still has it")
        run("UPDATE file_message SET stored_name = NULL, stored_key = NULL WHERE message_id = X'B4'")
        assertEquals(listOf<String?>("s4"), left())
        savedFile(message = "X'C2'", stored = "'s3', zeroblob(32)")
        run("UPDATE saved_file SET size = 4, stored_name = stored_name WHERE message_id = X'C2'")
        assertEquals(listOf<String?>("s4"), left(), "it still has it")
        run("UPDATE saved_file SET stored_name = NULL, stored_key = NULL WHERE message_id = X'C2'")
        assertEquals(listOf<String?>("s3", "s4"), left())

        run("DELETE FROM private_message")
        run("DELETE FROM saved_message")

        assertEquals(
            listOf<String?>("s1", "s2", "s3", "s4"),
            left(),
            "also by the cascade, and a row without a file leaves nothing",
        )
        assertEquals(listOf<Int?>(0, 0), listOf(count("file_message"), count("saved_file")))
    }
}
