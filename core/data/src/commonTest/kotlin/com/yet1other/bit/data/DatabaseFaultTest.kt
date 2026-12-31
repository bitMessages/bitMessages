package com.yet1other.bit.data

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.data.live.DefaultLiveAreaRepository
import com.yet1other.bit.data.live.LiveEvent
import com.yet1other.bit.data.live.LiveOutgoing
import com.yet1other.bit.data.live.LiveRetention
import com.yet1other.bit.data.live.LiveSender
import com.yet1other.bit.data.live.LiveSource
import com.yet1other.bit.data.live.NoMessaging
import com.yet1other.bit.data.peer.PeerRetention
import com.yet1other.bit.data.saved.DefaultSavedMessagesRepository
import com.yet1other.bit.data.settings.DefaultSettingsRepository
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.domain.settings.model.AppVersion
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * The repositories over a real database that refuses writes for a while (a full disk) and then works, without a
 * restart.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DatabaseFaultTest {
    private val disk = FailingDriver((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver)
    private var now = 1_000_000_000L
    private var nextId = 0
    private val random = RandomBytes { size -> ByteArray(size) { 0 }.also { it[0] = (++nextId).toByte() } }

    private class Air : LiveSource {
        override val events = MutableSharedFlow<LiveEvent>(extraBufferCapacity = 16)
        override val area = flowOf(LiveArea(0, bluetoothOn = null))
        var sent = 0

        override suspend fun broadcast(message: LiveOutgoing): Boolean {
            sent++
            return true
        }
    }

    private fun TestScope.dispatchers() =
        StandardTestDispatcher(testScheduler).let { AppDispatchers(default = it, io = it, unconfined = it) }

    private fun TestScope.daos() = DatabaseDaos.create(AppDatabase(disk), dispatchers())

    private fun live(block: suspend TestScope.(DefaultLiveAreaRepository, Air, DatabaseDaos) -> Unit) =
        runTest(timeout = 20.seconds) {
            val daos = daos()
            val air = Air()
            val repository =
                DefaultLiveAreaRepository(
                    daos.live,
                    air,
                    LiveRetention(daos.live, daos.settings),
                    PeerRetention(daos.peers, NoMessaging(), daos.settings),
                    WallClock { now + testScheduler.currentTime },
                    random,
                    dispatchers(),
                )
            repository.start()
            runCurrent()
            try {
                block(repository, air, daos)
            } finally {
                repository.close()
            }
        }

    private fun TestScope.tell(air: Air, event: LiveEvent) {
        assertTrue(air.events.tryEmit(event))
        runCurrent()
    }

    private fun hears(n: Int, text: String) =
        LiveEvent.Message(LiveSender(ByteArray(16) { 7 }, "Alex"), ByteArray(16) { n.toByte() }, text, null, now)

    private suspend fun DefaultLiveAreaRepository.texts() =
        lines().first().filterIsInstance<ChatMessage>().map { it.text }

    @Test
    fun theLiveAreaGoesOnAfterAMessageThatCannotBeStored() = live { repository, air, _ ->
        disk.full()
        tell(air, LiveEvent.AreaChanged(1))
        tell(air, hears(1, "lost"))
        assertFailsWith<Exception> { repository.sendText("mine", null) }
        advanceTimeBy(LiveRetention.SWEEP_EVERY_MS * 2) // the sweeps and the marks fail too
        assertEquals(1, repository.header(ChatId(1)).first().inArea)

        disk.works()
        tell(air, hears(2, "stored"))
        assertEquals(SendResult.Committed, repository.sendText("mine too", null))
        assertEquals(listOf("stored", "mine too"), repository.texts())
    }

    /**
     * Clear on leave is a promise: an entry the disk refused is done again, before a new mark hides that the phone was
     * away.
     */
    @Test
    fun clearOnLeaveClearsOnceTheDatabaseWorks() = live { repository, air, daos ->
        tell(air, LiveEvent.AreaChanged(1))
        tell(air, hears(1, "old area"))
        tell(air, LiveEvent.AreaChanged(0))
        advanceTimeBy(LiveRetention.CLEAR_AFTER_OUT_MS + 1)

        disk.fails = { "DELETE FROM live_message" in it }
        tell(air, LiveEvent.AreaChanged(1))
        advanceTimeBy(2 * LiveRetention.IN_AREA_MARK_EVERY_MS)
        assertTrue("old area" in repository.texts())
        tell(air, LiveEvent.AreaChanged(0))
        tell(air, LiveEvent.AreaChanged(1))
        assertTrue("old area" in repository.texts())

        disk.works()
        advanceTimeBy(LiveRetention.IN_AREA_MARK_EVERY_MS + 1)
        assertFalse("old area" in repository.texts())
        assertNotNull(daos.settings.value(LiveRetention.IN_AREA_AT).first())
    }

    /** The row of Saved is a read: a phone without room still shows it, and opening Chats writes nothing. */
    @Test
    fun savedMessagesShowOnAFullDiskOnceTheirChatIsThere() = runTest {
        val daos = daos()
        val saved = DefaultSavedMessagesRepository(daos.saved, daos.settings, WallClock { now }, random, NoFiles)
        assertTrue(saved.save(listOf(SavedItem("note", null))))
        disk.full()
        var shown: SavedSummary? = null
        backgroundScope.launch { saved.summary.collect { shown = it } }
        advanceTimeBy(500)
        assertEquals("note", shown?.lastText)
    }

    /** The chat lists collect it as long as the app is open, and its first look makes the chat. */
    @Test
    fun savedMessagesComeOnceTheirChatCanBeMade() = runTest {
        val daos = daos()
        val saved = DefaultSavedMessagesRepository(daos.saved, daos.settings, WallClock { now }, random, NoFiles)
        val thrown = mutableListOf<Throwable>()
        var shown: SavedSummary? = null
        disk.full()
        backgroundScope.launch(CoroutineExceptionHandler { _, e -> thrown += e }) {
            saved.summary.collect { shown = it }
        }
        advanceTimeBy(10_000)
        assertNull(shown)
        assertFailsWith<NotStoredException> { saved.save(listOf(SavedItem("note", null))) }

        disk.works()
        advanceTimeBy(10_000)
        assertNotNull(shown)
        assertTrue(saved.save(listOf(SavedItem("note", null))))
        runCurrent()
        assertEquals("note", shown?.lastText)
        assertEquals(emptyList(), thrown)
    }

    /**
     * Off and "no mark is owed" are one: a switch that says off must not let a mark out later, and one that failed
     * stays on.
     */
    @Test
    fun readReceiptsGoOffWholeOrNotAtAll() = runTest {
        val daos = daos()
        val peer = 1L.toBytes()
        val chat = daos.chats.ensurePrivateChat(peer, 1)
        daos.messages.insertIncoming(NewIncoming(ByteArray(16) { 2 }, chat, peer, 1, 10, 10, "a", 0)) { 10 }
        daos.messages.markReadUpTo(chat, ByteArray(16) { 2 }, tellPeer = true, nowMs = 1)
        val settings = DefaultSettingsRepository(daos.settings, daos.messages, AppVersion("1.0"))

        disk.fails = { "UPDATE chat" in it }
        assertFailsWith<Exception> { settings.setReadReceipts(false) }
        assertTrue(settings.readReceipts.first())

        disk.works()
        settings.setReadReceipts(false)
        assertFalse(settings.readReceipts.first())
        assertNull(daos.messages.owedReadMark(peer))
    }
}
