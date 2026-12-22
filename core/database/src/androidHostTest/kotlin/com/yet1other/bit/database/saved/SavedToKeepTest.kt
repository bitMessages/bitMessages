package com.yet1other.bit.database.saved

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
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

    private fun rows(): (String) -> List<List<String?>> = { sql ->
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

        assertEquals(listOf(SavedToKeep("first", "3F2A"), SavedToKeep("second", null)), savedToKeep(rows()))
    }

    @Test
    fun nothingWithoutAChoiceOrWithTheSwitchOn() = runTest {
        fill()
        assertNull(savedToKeep(rows()))

        settings.put(EraseSavedOnWipe.KEY, EraseSavedOnWipe.ON)
        assertNull(savedToKeep(rows()))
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
