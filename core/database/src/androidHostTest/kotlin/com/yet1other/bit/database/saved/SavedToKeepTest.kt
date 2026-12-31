package com.yet1other.bit.database.saved

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.DefaultChatDraftDao
import com.yet1other.bit.database.chat.StoredDraft
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.live.DefaultLiveDao
import com.yet1other.bit.database.live.LiveKind
import com.yet1other.bit.database.live.NewLiveEntry
import com.yet1other.bit.database.message.model.NewPhoto
import com.yet1other.bit.database.saved.model.NewSaved
import com.yet1other.bit.database.saved.model.NewSavedFile
import com.yet1other.bit.database.saved.model.NewSavedPhoto
import com.yet1other.bit.database.saved.model.NewSavedVoice
import com.yet1other.bit.database.setting.DefaultSettingDao
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest

/** What a wipe reads from the old database, on the real schema with the app's own writes. */
class SavedToKeepTest {

    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
            it.execute(null, "PRAGMA user_version = ${AppDatabase.Schema.version}", 0)
        }
    private val dispatchers = AppDispatchers(io = Dispatchers.Unconfined)
    private val settings = DefaultSettingDao(AppDatabase(driver), dispatchers)

    private fun rows(driver: SqlDriver = this.driver): (String) -> List<List<String?>> = { sql ->
        val columns = if (sql.startsWith("SELECT m.body")) 2 else 1
        driver
            .executeQuery(
                null,
                sql,
                { cursor ->
                    QueryResult.Value(
                        buildList { while (cursor.next().value) add(List(columns) { cursor.getString(it) }) },
                    )
                },
                0,
            )
            .value
    }

    private suspend fun fill() {
        DefaultSavedDao(AppDatabase(driver), dispatchers)
            .insert(
                listOf(
                    NewSaved(ByteArray(16) { 9 }, "first", atMs = 100, from = "3F2A"),
                    NewSaved(ByteArray(16) { 1 }, "second", 100, null),
                ),
            )
        DefaultLiveDao(AppDatabase(driver), dispatchers)
            .insert(
                NewLiveEntry(ByteArray(16) { 2 }, ByteArray(16) { 4 }, "Alex", LiveKind.TEXT, "live", null, 50, 50),
                50,
            )
    }

    @Test
    fun onlySavedMessagesInTheirOrderWhenTheSwitchIsOff() = runTest {
        fill()
        settings.put(EraseSavedOnWipe.KEY, EraseSavedOnWipe.OFF)
        val saved = DefaultSavedDao(AppDatabase(driver), dispatchers)
        saved.insert(listOf(NewSaved(ByteArray(16) { 3 }, "reply", 101, null, replyTo = ByteArray(16) { 9 })))
        saved.setReactions(ByteArray(16) { 9 }, listOf("👍"))

        assertEquals(
            listOf(SavedToKeep("first", "3F2A"), SavedToKeep("second", null), SavedToKeep("reply", null)),
            savedToKeep(rows()),
            "texts and author labels, not the reply or the reaction",
        )
    }

    @Test
    fun nothingWithoutAChoiceOrWithTheSwitchOn() = runTest {
        fill()
        assertNull(savedToKeep(rows()))

        settings.put(EraseSavedOnWipe.KEY, EraseSavedOnWipe.ON)
        assertNull(savedToKeep(rows()))
    }

    /**
     * ADR-052 amendment 1, rules 6 and 7: a voice note is never kept, also with the switch off, not even as an empty
     * note.
     */
    @Test
    fun aVoiceNoteIsLeftOutAndTheTextsAroundItStay() = runTest {
        fill()
        settings.put(EraseSavedOnWipe.KEY, EraseSavedOnWipe.OFF)
        val saved = DefaultSavedDao(AppDatabase(driver), dispatchers)
        val voice = NewSavedVoice(codec = 2, durationMs = 1_000, waveform = byteArrayOf(1), data = byteArrayOf(1, 7))
        saved.insertVoice(NewSaved(ByteArray(16) { 5 }, "", atMs = 101, from = null), voice)
        saved.insert(
            listOf(NewSaved(ByteArray(16) { 6 }, "after it", atMs = 102, from = null, replyTo = ByteArray(16) { 5 })),
        )

        assertEquals(
            listOf(SavedToKeep("first", "3F2A"), SavedToKeep("second", null), SavedToKeep("after it", null)),
            savedToKeep(rows()),
        )
    }

    /**
     * ADR-049 §4: photos in Saved are always erased, also with the switch off, and no caption stays behind without its
     * photo.
     */
    @Test
    fun aPhotoIsLeftOutWithItsCaptionAndTheTextsAroundItStay() = runTest {
        fill()
        settings.put(EraseSavedOnWipe.KEY, EraseSavedOnWipe.OFF)
        val saved = DefaultSavedDao(AppDatabase(driver), dispatchers)
        val photos =
            listOf("a caption", "").mapIndexed { n, caption ->
                NewSavedPhoto(
                    NewSaved(ByteArray(16) { (5 + n).toByte() }, caption, atMs = 101, from = null),
                    NewPhoto(1, 1, "LEHV6n"),
                    byteArrayOf(1),
                )
            }
        saved.insertPhotos(photos)
        saved.insert(listOf(NewSaved(ByteArray(16) { 8 }, "after it", atMs = 102, from = null)))

        assertEquals(
            listOf(SavedToKeep("first", "3F2A"), SavedToKeep("second", null), SavedToKeep("after it", null)),
            savedToKeep(rows()),
        )
    }

    /** ADR-049 §4: the same for a file. */
    @Test
    fun aFileIsLeftOutWithItsCaptionAndTheTextsAroundItStay() = runTest {
        fill()
        settings.put(EraseSavedOnWipe.KEY, EraseSavedOnWipe.OFF)
        val saved = DefaultSavedDao(AppDatabase(driver), dispatchers)
        saved.insertFile(
            NewSavedFile(
                NewSaved(ByteArray(16) { 5 }, "a caption", atMs = 101, from = null),
                "a.pdf",
                3,
                "s1",
                ByteArray(32),
            ),
        )
        saved.insert(listOf(NewSaved(ByteArray(16) { 8 }, "after it", atMs = 102, from = null)))

        assertEquals(
            listOf(SavedToKeep("first", "3F2A"), SavedToKeep("second", null), SavedToKeep("after it", null)),
            savedToKeep(rows()),
        )
    }

    /** An unsent note is not a Saved message: the user kept nothing of it. */
    @Test
    fun aDraftInSavedIsLeftOut() = runTest {
        fill()
        settings.put(EraseSavedOnWipe.KEY, EraseSavedOnWipe.OFF)
        val chat = DefaultSavedDao(AppDatabase(driver), dispatchers).ensureChat(1)
        DefaultChatDraftDao(AppDatabase(driver), dispatchers)
            .setDraft(chat, StoredDraft("unsent", ByteArray(16) { 9 }, 1))

        assertEquals(listOf(SavedToKeep("first", "3F2A"), SavedToKeep("second", null)), savedToKeep(rows()))
    }

    /** A voice row is never empty-bodied by chance: a note with a text and a voice is still left out. */
    @Test
    fun aVoiceRowIsLeftOutByItsVoiceNotByItsEmptyText() = runTest {
        settings.put(EraseSavedOnWipe.KEY, EraseSavedOnWipe.OFF)
        DefaultSavedDao(AppDatabase(driver), dispatchers)
            .insert(listOf(NewSaved(ByteArray(16) { 5 }, "a caption", atMs = 1, from = null)))
        driver.execute(
            null,
            "INSERT INTO saved_voice(message_id, codec, duration_ms, waveform, data) VALUES (X'${"05".repeat(16)}', 2, 1000, X'01', X'0107')",
            0,
        )

        assertEquals(emptyList(), savedToKeep(rows()))
    }

    /** 0: the file was made and never filled. A newer one may mean something else by the same names. */
    @Test
    fun nothingFromAnEmptyOrANewerSchema() = runTest {
        fill()
        settings.put(EraseSavedOnWipe.KEY, EraseSavedOnWipe.OFF)

        for (version in listOf(0, AppDatabase.Schema.version + 1)) {
            driver.execute(null, "PRAGMA user_version = $version", 0)
            assertNull(savedToKeep(rows()), "schema $version")
        }
    }
}
