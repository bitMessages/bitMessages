package com.yet1other.bit.database.saved

import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.file.DefaultFileDao
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.message.DefaultMessageDao
import com.yet1other.bit.database.message.model.NewPhoto
import com.yet1other.bit.database.saved.model.NewSaved
import com.yet1other.bit.database.saved.model.NewSavedFile
import com.yet1other.bit.database.saved.model.NewSavedPhoto
import com.yet1other.bit.database.saved.model.NewSavedVoice
import com.yet1other.bit.database.saved.model.SavedEdit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class SavedDaoTest {

    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
        }
    private val database = AppDatabase(driver)
    private val nino = ByteArray(8) { 0x4E }

    private fun TestScope.dispatchers() = AppDispatchers(io = StandardTestDispatcher(testScheduler))

    private fun TestScope.dao() = DefaultSavedDao(database, dispatchers())

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

    @Test
    fun theChatIsMadeOnceAndHasNoPeer() = runTest {
        val saved = dao()
        assertNull(saved.summary().first())

        val first = saved.ensureChat(nowMs = 10)
        val again = saved.ensureChat(nowMs = 20)

        assertEquals(first, again)
        assertTrue(saved.isSavedChat(first))
        assertEquals(first, saved.summary().first()?.chat_id)
    }

    @Test
    fun rowsKeepTheOrderTheyWereSavedInAndTheAuthorLabel() = runTest {
        val saved = dao()

        saved.insert(listOf(NewSaved(id(9), "first", atMs = 100, from = "3F2A"), NewSaved(id(1), "second", 100, null)))
        saved.insert(listOf(NewSaved(id(5), "third", atMs = 50, from = null)))

        val rows = saved.messages().first()
        assertEquals(listOf("first", "second", "third"), rows.map { it.body })
        assertEquals(listOf("3F2A", null, null), rows.map { it.forwarded_from })
        assertEquals("third", saved.summary().first()?.last_body)
    }

    @Test
    fun aRestoreRunsOncePerDatabaseAndNeverChangesAChoice() = runTest {
        val saved = dao()
        fun choice() = database.settingQueries.valueOf(EraseSavedOnWipe.KEY).executeAsOneOrNull()
        saved.restoreOnce(listOf(NewSaved(id(1), "kept", atMs = 10, from = "3F2A")), nowMs = 10)
        assertEquals(EraseSavedOnWipe.OFF, choice())

        database.settingQueries.put(EraseSavedOnWipe.KEY, EraseSavedOnWipe.ON)
        saved.restoreOnce(listOf(NewSaved(id(2), "kept", atMs = 20, from = "3F2A")), nowMs = 20)

        assertEquals(listOf("kept"), saved.messages().first().map { it.body })
        assertEquals(EraseSavedOnWipe.ON, choice())
    }

    @Test
    fun savedRowsNeverReachTheMeshQueriesNorMoveTheOwnSequence() = runTest {
        val dispatchers = dispatchers()
        val chats = DefaultChatDao(database, dispatchers)
        val messages = DefaultMessageDao(database, dispatchers)
        val saved = dao()
        chats.ensurePrivateChat(nino, nowMs = 1)
        val seqBefore = database.messageQueries.nextOwnSeq().awaitAsOne()

        saved.insert(listOf(NewSaved(id(1), "note", atMs = 10, from = null)))

        assertEquals(seqBefore, database.messageQueries.nextOwnSeq().awaitAsOne())
        assertNull(messages.outgoingForSend(id(1)))
        assertEquals(1, chats.chatSummaries().first().size)
        val savedId = saved.summary().first()!!.chat_id
        assertNull(chats.chat(savedId).first())
        assertNull(chats.peerOf(savedId))
    }

    @Test
    fun deleteRemovesOnlySavedRows() = runTest {
        val saved = dao()
        val live = com.yet1other.bit.database.live.DefaultLiveDao(database, dispatchers())
        saved.insert(listOf(NewSaved(id(1), "note", atMs = 10, from = null)))
        live.insert(
            com.yet1other.bit.database.live.NewLiveEntry(id(2), null, null, "TEXT", "live", null, 20, null),
            seenAtMs = 20,
        )

        assertEquals(1, saved.delete(listOf(id(1), id(2))))

        assertTrue(saved.messages().first().isEmpty())
        assertEquals(1, live.entries().first().size)
        assertFalse(saved.isSavedChat(-1))
        assertNotEquals(0L, database.messageQueries.countById(id(2)).awaitAsOne())
    }

    private fun voice(bytes: Int = 4) =
        NewSavedVoice(
            codec = 2,
            durationMs = 1_500,
            waveform = byteArrayOf(1, 40, 255.toByte()),
            data = ByteArray(bytes) { 3 },
        )

    @Test
    fun aVoiceNoteIsStoredWithItsRowAndReadBack() = runTest {
        val saved = dao()
        saved.insert(listOf(NewSaved(id(1), "text", atMs = 10, from = null)))

        assertTrue(saved.insertVoice(NewSaved(id(2), "", atMs = 10, from = null, replyTo = id(1)), voice()))

        val rows = saved.messages().first()
        assertEquals(listOf("text", ""), rows.map { it.body })
        assertEquals(listOf(null, 1_500L), rows.map { it.voice_duration_ms })
        assertEquals(listOf(null, 2L), rows.map { it.voice_codec })
        assertEquals(listOf(1, 40, 255), rows[1].voice_waveform!!.map { it.toInt() and 0xFF })
        assertEquals("text", rows[1].reply_body)
        assertEquals(1_500L, saved.summary().first()?.last_voice_ms)
        assertEquals(List(4) { 3.toByte() }, saved.voiceData(id(2))!!.toList())
        assertNull(saved.voiceData(id(1)), "a text has no voice")
    }

    @Test
    fun aVoiceNoteWithATakenIdStoresNothing() = runTest {
        val saved = dao()
        saved.insert(listOf(NewSaved(id(1), "text", atMs = 10, from = null)))

        assertFalse(saved.insertVoice(NewSaved(id(1), "", atMs = 20, from = null), voice()))

        assertEquals(listOf("text"), saved.messages().first().map { it.body })
        assertNull(saved.voiceData(id(1)))
    }

    @Test
    fun deletingAVoiceNoteDeletesItsAudio() = runTest {
        val saved = dao()
        saved.insertVoice(NewSaved(id(1), "", atMs = 10, from = null), voice())
        saved.insertVoice(NewSaved(id(2), "", atMs = 11, from = null), voice())

        assertEquals(1, saved.delete(listOf(id(1))))

        assertNull(saved.voiceData(id(1)))
        assertEquals(1, database.savedQueries.savedMessages().executeAsList().count { it.voice_duration_ms != null })
        assertTrue(saved.voiceData(id(2)) != null, "the other note keeps its audio")
    }

    @Test
    fun aSavedVoiceNoteNeverReachesTheMeshQueries() = runTest {
        val dispatchers = dispatchers()
        val chats = DefaultChatDao(database, dispatchers)
        val messages = DefaultMessageDao(database, dispatchers)
        val saved = dao()
        val chat = chats.ensurePrivateChat(nino, nowMs = 1)
        val seqBefore = database.messageQueries.nextOwnSeq().awaitAsOne()

        saved.insertVoice(NewSaved(id(1), "", atMs = 10, from = null), voice())

        assertEquals(seqBefore, database.messageQueries.nextOwnSeq().awaitAsOne())
        assertNull(messages.outgoingForSend(id(1)))
        assertNull(messages.mediaArrived(id(1)), "the parts and media of private messages know nothing of it")
        assertNull(messages.details(chat, id(1)))
        assertEquals(0L, database.mediaQueries.mediaOf(id(1)).executeAsList().size.toLong())
        assertEquals(1, chats.chatSummaries().first().size)
    }

    /**
     * ADR-052 amendment 1, ADR-049: no query outside Saved.sq names these tables, so none of the mesh can read them.
     * But Storage.sq (ADR-063), which takes only how big a content is.
     */
    @Test
    fun onlySavedQueriesNameSavedVoiceAndSavedPhoto() {
        val queries = java.io.File("src/commonMain/sqldelight").walkTopDown().filter { it.extension == "sq" }.toList()
        assertTrue(queries.size > 5, "the .sq files were found")
        for (table in listOf("saved_voice", "saved_photo")) {
            assertEquals(
                listOf("Saved.sq", "Storage.sq"),
                queries.filter { table in it.readText() }.map { it.name }.sorted(),
                table,
            )
        }
        val storage =
            queries
                .single { it.name == "Storage.sq" }
                .readText()
                .lines()
                .filterNot { it.startsWith("--") }
                .joinToString("\n")
        assertEquals(2, Regex("length\\([vp]\\.data\\)").findAll(storage).count())
        assertFalse(
            Regex("(?<!length\\()[vp]\\.data(?! IS NOT NULL)").containsMatchIn(storage),
            "the content itself is not read",
        )
        // Only the names of the stored files, for the disk to be cleaned by.
        assertEquals(
            listOf("File.sq", "Saved.sq", "Storage.sq"),
            queries.filter { "saved_file" in it.readText() }.map { it.name }.sorted(),
        )
    }

    @Test
    fun aFileHasItsNameAndGoesWithItsRow() = runTest {
        val saved = dao()
        val files = DefaultFileDao(database, dispatchers())
        saved.insertFile(
            NewSavedFile(NewSaved(id(1), "a caption", atMs = 10, from = null), "a.pdf", 3, "s1", ByteArray(32) { 5 }),
        )
        saved.insert(listOf(NewSaved(id(2), "an answer", atMs = 11, from = null, replyTo = id(1))))

        val rows = saved.messages().first()
        assertEquals(
            listOf("a caption|a.pdf|3|null", "an answer|null|null|a.pdf"),
            rows.map { "${it.body}|${it.file_name}|${it.file_size}|${it.reply_file}" },
        )
        assertEquals("s1", saved.file(id(1))?.stored_name)
        assertNull(saved.file(id(2)))
        assertEquals(SavedEdit.NotAllowed, saved.edit(id(1), "changed", nowMs = 12, caption = "changed"))
        assertEquals("a caption", saved.messages().first().first().body)
        assertEquals(setOf("s1"), files.storedNames())

        val left = mutableListOf<List<String>>()
        backgroundScope.launch { files.left().collect { left += it } }
        runCurrent()
        saved.delete(listOf(id(1)))
        runCurrent()
        assertEquals(listOf(emptyList(), listOf("s1")), left, "whoever deletes from the disk is told")
        files.forgetLeft(listOf("s1"))
        runCurrent()
        assertEquals(emptyList(), left.last())
        assertEquals(emptySet(), files.storedNames())
    }

    /** "Removed from this phone" comes later: the row stays, and every reader finds nothing where the content was. */
    @Test
    fun contentThatWasRemovedLeavesTheRowAndHoldsBackNoOtherFile() = runTest {
        val saved = dao()
        val files = DefaultFileDao(database, dispatchers())
        saved.insertVoice(NewSaved(id(1), "", atMs = 10, from = null), voice())
        saved.insertPhotos(
            listOf(
                NewSavedPhoto(
                    NewSaved(id(2), "a caption", atMs = 11, from = null),
                    NewPhoto(4, 3, "h", album = null),
                    ByteArray(5),
                ),
            ),
        )
        for (n in 3..5) saved.insertFile(
            NewSavedFile(NewSaved(id(n), "", atMs = n + 10L, from = null), "$n.pdf", 3, "s$n", ByteArray(32)),
        )

        driver.execute(null, "UPDATE saved_voice SET data = NULL", 0)
        driver.execute(null, "UPDATE saved_photo SET data = NULL", 0)
        driver.execute(
            null,
            "UPDATE saved_file SET stored_name = NULL, stored_key = NULL WHERE stored_name IN ('s3', 's4')",
            0,
        )

        assertEquals(5, saved.messages().first().size)
        assertNull(saved.voiceData(id(1)))
        assertNull(saved.photoData(id(2)))
        assertNull(saved.file(id(3))?.stored_name)
        assertEquals("5.pdf", saved.summary().first()?.last_file)
        assertEquals(listOf("s3", "s4"), files.left().first())
        assertEquals(setOf("s5"), files.storedNames())

        saved.delete(listOf(id(3), id(5)))
        assertEquals(
            listOf("s3", "s4", "s5"),
            files.left().first(),
            "s4 has a row without a file, and the others still go",
        )
        assertEquals(emptySet(), files.storedNames())
    }
}
