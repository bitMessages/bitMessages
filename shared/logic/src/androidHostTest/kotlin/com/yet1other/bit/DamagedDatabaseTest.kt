package com.yet1other.bit

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.driver.DatabaseKey
import com.yet1other.bit.database.driver.DatabaseOpening
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.health.DatabaseCheck
import com.yet1other.bit.database.health.FileCondition
import com.yet1other.bit.di.MemoryFileDisk
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.HistoryPlace
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent.Why
import com.yet1other.bit.wipe.DatabaseSwitch
import com.yet1other.bit.wipe.DefaultWipeService
import com.yet1other.bit.wipe.MapSecretStore
import com.yet1other.bit.wipe.MemoryMarker
import com.yet1other.bit.wipe.QuietRadio
import com.yet1other.bit.wipe.RadioSwitch
import com.yet1other.bit.wipe.StoreCalls
import com.yet1other.bit.wipe.WipeSteps
import com.yet1other.bit.wipe.WipeTestGraph
import dev.zacsweers.metro.createGraphFactory
import java.io.File
import java.nio.file.Files
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** The real graph over a file with a page that cannot be read (ADR-006): the app closes, and the file waits as it was for the next try. */
class DamagedDatabaseTest {

    private val dir: File = Files.createTempDirectory("damaged").toFile()
    private val file = File(dir, "app.db")
    private val graphs = mutableListOf<WipeTestGraph>()

    @Volatile private var pageIsBad = false
    @Volatile private var condition = FileCondition.Whole

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun TestScope.launcher(): AppLauncher {
        val databases = DatabaseSwitch(StandardTestDispatcher(testScheduler))
        val check = DatabaseCheck { condition }
        val steps = object : WipeSteps {
            override suspend fun stopRuntime() = fail("nothing is wiped")
            override suspend fun eraseKeys() = fail("the key stays")
            override suspend fun eraseDatabase() = fail("the file stays")
            override suspend fun eraseFiles() = fail("the files stay")
            override suspend fun clearSystemTraces() = fail("nothing is wiped")
        }
        return AppLauncher(
            wipe = DefaultWipeService(MemoryMarker(), steps, backgroundScope, MonotonicClock { testScheduler.currentTime }) {},
            radios = RadioSwitch({ QuietRadio }, CoroutineScope(SupervisorJob() + Dispatchers.Default)),
            databases = databases,
            keyCalls = StoreCalls(),
            scope = backgroundScope,
            open = { DatabaseOpening.Ready(DatabaseKey(ByteArray(DatabaseKey.SIZE))) },
            databaseExists = file::exists,
            check = { check },
            stopApp = {},
            createGraph = {
                val factory = databases.current(
                    { DriverResult.Ok(BadPage(JdbcSqliteDriver("jdbc:sqlite:${file.path}", Properties(), AppDatabase.Schema.synchronous()))) },
                    check,
                )
                createGraphFactory<WipeTestGraph.Factory>().create(factory, MapSecretStore(), MemoryFileDisk()).also { graphs += it }
            },
        )
    }

    private suspend fun texts(graph: WipeTestGraph) = withContext(Dispatchers.Default) {
        withTimeout(10_000) {
            graph.chatHistory.history(graph.savedMessages.chat(), HistoryPlace.Newest).window.first().entries.filterIsInstance<ChatMessage>().map { it.text }
        }
    }

    private suspend fun save(graph: WipeTestGraph, text: String) = withContext(Dispatchers.Default) { graph.savedMessages.save(listOf(SavedItem(text, from = null))) }

    @Test
    fun theFileStaysAsItWasAndOpensWhenItIsWholeAgain() = runTest {
        val launcher = launcher()
        save(graphs.single(), "Gate code 4417")

        condition = FileCondition.Damaged
        pageIsBad = true
        // Whatever asks: here the write that finds the chat of Saved messages.
        val reader = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        reader.launch { runCatching { texts(graphs.single()) } }
        runBlocking { withTimeout(10_000) { while (!met) Thread.sleep(5) } }
        testScheduler.advanceTimeBy(20_000)
        assertEquals(Why.Damaged, assertIs<AppStart.DatabaseClosed>(launcher.start.value).launch.why)
        val before = file.readBytes()

        // The page can be read again, and a part of the closed app still wants to write.
        pageIsBad = false
        reader.launch { runCatching { graphs.single().savedMessages.save(listOf(SavedItem("Too late", from = null))) } }
        withContext(Dispatchers.Default) { Thread.sleep(300) }
        assertContentEquals(before, file.readBytes(), "nothing is written, repaired or erased")

        condition = FileCondition.Whole
        val next = launcher.tryAgain()

        assertTrue(assertIs<AppStart.Ready>(next).launch.restoresState)
        assertEquals(2, graphs.size)
        assertNotSame(graphs.first(), graphs.last())
        assertEquals(listOf("Gate code 4417"), texts(graphs.last()))
    }

    @Volatile private var met = false

    private inner class BadPage(private val driver: SqlDriver) : SqlDriver by driver {
        private fun check() {
            if (!pageIsBad) return
            met = true
            throw IllegalStateException("[SQLITE_CORRUPT] The database disk image is malformed")
        }

        override fun execute(identifier: Int?, sql: String, parameters: Int, binders: (SqlPreparedStatement.() -> Unit)?): QueryResult<Long> {
            check()
            return driver.execute(identifier, sql, parameters, binders)
        }

        override fun <R> executeQuery(
            identifier: Int?,
            sql: String,
            mapper: (SqlCursor) -> QueryResult<R>,
            parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?,
        ): QueryResult<R> {
            check()
            return driver.executeQuery(identifier, sql, mapper, parameters, binders)
        }
    }
}
