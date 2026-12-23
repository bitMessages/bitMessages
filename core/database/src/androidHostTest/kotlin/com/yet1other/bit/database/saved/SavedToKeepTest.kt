package com.yet1other.bit.database.saved

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.live.DefaultLiveDao
import com.yet1other.bit.database.live.LiveKind
import com.yet1other.bit.database.live.NewLiveEntry
import com.yet1other.bit.database.setting.DefaultSettingDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What a wipe reads from the old database, on the real schema with the app's own writes. */
class SavedToKeepTest {

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
        AppDatabase.Schema.synchronous().create(it)
        it.execute(null, "PRAGMA user_version = ${AppDatabase.Schema.version}", 0)
    }
    private val dispatchers = AppDispatchers(io = Dispatchers.Unconfined)
    private val settings = DefaultSettingDao(AppDatabase(driver), dispatchers)

    private fun rows(driver: SqlDriver = this.driver): (String) -> List<List<String?>> = { sql ->
        val columns = if (sql.startsWith("SELECT m.body")) 2 else 1
        driver.executeQuery(
            null,
            sql,
            { cursor -> QueryResult.Value(buildList { while (cursor.next().value) add(List(columns) { cursor.getString(it) }) }) },
            0,
        ).value
    }

    private suspend fun fill() {
        DefaultSavedDao(AppDatabase(driver), dispatchers).insert(
            listOf(NewSaved(ByteArray(16) { 9 }, "first", atMs = 100, from = "3F2A"), NewSaved(ByteArray(16) { 1 }, "second", 100, null)),
        )
        DefaultLiveDao(AppDatabase(driver), dispatchers)
            .insert(NewLiveEntry(ByteArray(16) { 2 }, ByteArray(16) { 4 }, "Alex", LiveKind.TEXT, "live", null, 50, 50), 50)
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

    /** A wipe can start on a file this build never opened: the update came and the app was not started since. */
    @Test
    fun theSameFromTheTableOfSchemasSixAndSeven() {
        for (version in 6L..7L) {
            val file = Files.createTempFile("schema", ".db").toFile()
            File("src/commonMain/sqldelight/databases/1.db").copyTo(file, overwrite = true)
            JdbcSqliteDriver("jdbc:sqlite:${file.path}").use { old ->
                AppDatabase.Schema.synchronous().migrate(old, 1, version)
                listOf(
                    "INSERT INTO chat(chat_id, kind, peer_id, unread, last_activity) VALUES (1, 'SAVED', NULL, 0, 2), (2, 'LIVE', NULL, 0, 3)",
                    "INSERT INTO message(message_id, chat_id, sender, sender_seq, sent_at, sort_key, kind, body, status, sender_name) VALUES " +
                        "(X'02', 1, NULL, 0, 2, 2, 'TEXT', 'second', 'SAVED', NULL), (X'01', 1, NULL, 0, 1, 1, 'TEXT', 'first', 'SAVED', '3F2A'), " +
                        "(X'03', 2, NULL, 0, 3, 3, 'TEXT', 'live', 'SENT', NULL)",
                    "INSERT INTO setting(key, value) VALUES ('${EraseSavedOnWipe.KEY}', '${EraseSavedOnWipe.OFF}')",
                    "PRAGMA user_version = $version",
                ).forEach { old.execute(null, it, 0) }

                assertEquals(listOf(SavedToKeep("first", "3F2A"), SavedToKeep("second", null)), savedToKeep(rows(old)), "schema $version")
            }
            file.delete()
        }
    }

    /** Schema 8 is the first with saved_message; the app may have been updated and not started since, as above. */
    @Test
    fun theSameFromTheTableOfSchemaEight() {
        val file = Files.createTempFile("schema", ".db").toFile()
        File("src/commonMain/sqldelight/databases/1.db").copyTo(file, overwrite = true)
        JdbcSqliteDriver("jdbc:sqlite:${file.path}").use { old ->
            AppDatabase.Schema.synchronous().migrate(old, 1, 8)
            listOf(
                "INSERT INTO chat(chat_id, kind, peer_id, unread, last_activity) VALUES (1, 'SAVED', NULL, 0, 2)",
                "INSERT INTO saved_message(message_id, chat_id, sent_at, sort_key, body, forwarded_from) VALUES " +
                    "(X'02', 1, 2, 2, 'second', NULL), (X'01', 1, 1, 1, 'first', '3F2A')",
                "INSERT INTO setting(key, value) VALUES ('${EraseSavedOnWipe.KEY}', '${EraseSavedOnWipe.OFF}')",
                "PRAGMA user_version = 8",
            ).forEach { old.execute(null, it, 0) }

            assertEquals(listOf(SavedToKeep("first", "3F2A"), SavedToKeep("second", null)), savedToKeep(rows(old)))
        }
        file.delete()
    }

    /** 5 had no Saved messages; a newer one may mean something else by the same names. */
    @Test
    fun nothingFromAnOlderOrANewerSchema() = runTest {
        fill()
        settings.put(EraseSavedOnWipe.KEY, EraseSavedOnWipe.OFF)

        for (version in listOf(5, AppDatabase.Schema.version + 1)) {
            driver.execute(null, "PRAGMA user_version = $version", 0)
            assertNull(savedToKeep(rows()), "schema $version")
        }
    }
}
