package com.yet1other.bit.data.live

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.domain.live.LiveAuthor
import com.yet1other.bit.domain.live.LiveEntry
import com.yet1other.bit.domain.live.LiveSendResult
import com.yet1other.bit.domain.live.PeerKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

private class FakeLiveSource : LiveSource {
    override val events = MutableSharedFlow<LiveEvent>(extraBufferCapacity = 16)
    val sent = mutableListOf<LiveOutgoing>()
    var accepts = true

    override suspend fun broadcast(message: LiveOutgoing): Boolean {
        if (accepts) sent += message
        return accepts
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultLiveRepositoryTest {

    private val dao = FakeLiveDao()
    private val settings = FakeSettingDao()
    private val source = FakeLiveSource()
    private var now = 1_000_000L
    private var nextId = 0
    private val alex = LiveSender(ByteArray(16) { 0xB7.toByte() }, "Alex")

    private fun TestScope.repository(): DefaultLiveRepository = DefaultLiveRepository(
        live = dao,
        source = source,
        retention = LiveRetention(dao, settings),
        wall = WallClock { now },
        random = RandomBytes { size -> ByteArray(size) { (++nextId).toByte() } },
        dispatchers = AppDispatchers(default = StandardTestDispatcher(testScheduler)),
    )

    private fun TestScope.started(): DefaultLiveRepository = repository().also {
        it.start()
        it.start()
        runCurrent()
    }

    /** Runs [block] with a repository and always stops it: its sweep loop would keep the test scheduler busy. */
    private fun live(history: LiveHistory? = null, block: suspend TestScope.(DefaultLiveRepository) -> Unit) = runTest {
        if (history != null) settings.put(LiveRetention.KEY, history.value)
        val repository = started()
        try {
            block(repository)
        } finally {
            repository.close()
        }
    }

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

    private fun TestScope.receive(packet: LiveEvent.Received) {
        assertTrue(source.events.tryEmit(packet))
        runCurrent()
    }

    private fun TestScope.area(count: Int) {
        assertTrue(source.events.tryEmit(LiveEvent.AreaChanged(count)))
        runCurrent()
    }

    @Test
    fun aReceivedMessageIsInTheHistoryWithItsAuthor() = live { repository ->
        area(1)

        receive(LiveEvent.Message(alex, id(1), "power bank?", replyTo = id(9), sentAtMs = now - 5))

        val entry = assertIs<LiveEntry.Message>(repository.entries().first().single())
        val hex = alex.fingerprint.toHex()
        assertEquals(LiveAuthor(PeerKey(hex), "Alex", colorIndex = 0xB7 % 8, fingerprintSuffix = "B7B7"), entry.author)
        assertEquals("power bank?", entry.text)
        assertEquals(MessageKey(id(9).toHex()), entry.replyTo)
        assertEquals(Instant.fromEpochMilliseconds(now - 5), entry.at)
    }

    @Test
    fun aMessageFromTheFutureSortsAtReceiveTime() = live { repository ->
        area(1)

        receive(LiveEvent.Message(alex, id(1), "hi", replyTo = null, sentAtMs = now + 60_000))

        assertEquals(Instant.fromEpochMilliseconds(now), repository.entries().first().single().at)
    }

    @Test
    fun aDuplicateOrInvalidPacketIsDropped() = live { repository ->
        area(1)

        receive(LiveEvent.Message(alex, id(1), "hi", null, now))
        receive(LiveEvent.Message(alex, id(1), "hi again", null, now))
        receive(LiveEvent.Message(alex, id(2), "a".repeat(501), null, now))
        receive(LiveEvent.Message(alex, id(3), "  ", null, now))
        receive(LiveEvent.Message(LiveSender(ByteArray(8), "Short"), id(4), "hi", null, now))

        assertEquals(listOf("hi"), repository.entries().first().map { (it as LiveEntry.Message).text })
    }

    @Test
    fun joinedAndYouLeftAreLines() = live { repository ->
        area(2)
        receive(LiveEvent.Joined(alex))
        now += 1
        area(0)

        val entries = repository.entries().first()
        assertEquals("Alex", assertIs<LiveEntry.Joined>(entries[0]).author.nickname)
        assertEquals(Instant.fromEpochMilliseconds(now), assertIs<LiveEntry.YouLeft>(entries[1]).at)
    }

    @Test
    fun aSendIsBroadcastThenKeptAsYours() = live { repository ->
        area(1)
        receive(LiveEvent.Message(alex, id(100), "power bank?", null, now))
        now += 1

        assertEquals(LiveSendResult.Sent, repository.send("  tent 4 ", MessageKey(id(100).toHex())))

        val outgoing = source.sent.single()
        assertEquals("tent 4", outgoing.text)
        assertContentEquals(id(100), outgoing.replyTo)
        val mine = assertIs<LiveEntry.Message>(repository.entries().first().last())
        assertEquals(null, mine.author)
        assertEquals(MessageKey(outgoing.messageId.toHex()), mine.key)
        assertEquals(MessageKey(id(100).toHex()), mine.replyTo)
    }

    @Test
    fun aSendIsRefusedOutOfTheAreaOrInvalid() = live { repository ->

        assertEquals(LiveSendResult.OutOfArea, repository.send("hi", null))
        area(1)
        assertEquals(LiveSendResult.Invalid, repository.send(" ", null))
        assertEquals(LiveSendResult.Invalid, repository.send("я".repeat(251), null))
        source.accepts = false
        assertEquals(LiveSendResult.OutOfArea, repository.send("hi", null), "no link took it")

        assertEquals(emptyList(), repository.entries().first())
    }

    @Test
    fun startReturnsSubscribedToTheSource() = runTest {
        val repository = repository()
        try {
            repository.start()

            assertEquals(1, source.events.subscriptionCount.value, "subscribed before start() returned")
        } finally {
            repository.close()
        }
    }

    @Test
    fun aPeersFirstMessageRightAfterEnteringAnAreaSurvivesTheClear() = live { repository ->
        area(1)
        receive(LiveEvent.Message(alex, id(1), "old area", null, now))
        area(0)
        now += LiveRetention.CLEAR_AFTER_OUT_MS + 1

        // The link comes up and the peer sends at once: both are queued before the recorder runs.
        assertTrue(source.events.tryEmit(LiveEvent.AreaChanged(1)))
        assertTrue(source.events.tryEmit(LiveEvent.Message(alex, id(2), "first in the new area", null, now)))
        runCurrent()

        assertEquals(listOf("first in the new area"), repository.entries().first().map { (it as LiveEntry.Message).text })
    }

    @Test
    fun theAreaCountComesFromTheSource() = live { repository ->
        area(4)

        assertEquals(LiveArea(4), repository.area.first())
    }

    @Test
    fun aShortGapKeepsTheHistory() = live { repository ->
        area(1)
        receive(LiveEvent.Message(alex, id(1), "before the gap", null, now))
        area(0)
        now += 20_000
        area(1)

        assertEquals(2, repository.entries().first().size, "the message and the left line")
    }

    @Test
    fun enteringAnAreaAfterMoreThan5MinutesOutClearsTheOldHistoryByDefault() = live { repository ->
        area(1)
        receive(LiveEvent.Message(alex, id(1), "old area", null, now))
        area(0)
        assertEquals(2, repository.entries().first().size, "readable while out of the area")

        now += LiveRetention.CLEAR_AFTER_OUT_MS + 1
        area(1)
        receive(LiveEvent.Message(alex, id(2), "new area", null, now))

        assertEquals(listOf("new area"), repository.entries().first().map { (it as LiveEntry.Message).text })
    }

    @Test
    fun oneDayKeepsTheHistoryAcrossAreasAndTheSweepDropsOldRows() = live(LiveHistory.OneDay) { repository ->
        area(1)
        receive(LiveEvent.Message(alex, id(1), "old", null, now))
        area(0)
        now += LiveRetention.CLEAR_AFTER_OUT_MS + 1
        area(1)
        assertEquals(2, repository.entries().first().size, "the message and the left line are still there")

        now += LiveRetention.KEEP_MS + 1
        advanceTimeBy(LiveRetention.SWEEP_EVERY_MS + 1)

        assertEquals(emptyList(), repository.entries().first())
    }

    @Test
    fun aReplayAfterTheHistoryWasClearedIsNotShownAgainFor30Minutes() = live { repository ->
        area(1)
        receive(LiveEvent.Message(alex, id(1), "once", null, now))
        area(0)
        now += LiveRetention.CLEAR_AFTER_OUT_MS + 1
        area(1)
        assertEquals(emptyList(), repository.entries().first(), "cleared on entering an area again")

        now += 9 * 60 * 1000
        receive(LiveEvent.Message(alex, id(1), "once", null, now))
        assertEquals(emptyList(), repository.entries().first(), "the replay is dropped")

        now += LiveRetention.SWEEP_EVERY_MS
        advanceTimeBy(LiveRetention.SWEEP_EVERY_MS + 1)
        receive(LiveEvent.Message(alex, id(1), "once", null, now))
        assertEquals(1, repository.entries().first().size, "forgotten after the 30 min, by the next sweep")
    }

    @Test
    fun receivedTextAndNicknamesAreMadeSafeToShow() = live { repository ->
        area(1)
        val spoof = LiveSender(alex.fingerprint, "Alex\u202E\u0007")
        receive(LiveEvent.Message(spoof, id(1), "  hi\u202Ethere\u0000 ", null, now))
        receive(LiveEvent.Message(alex, id(2), " \t\n ", null, now))
        receive(LiveEvent.Joined(LiveSender(alex.fingerprint, "\u202E")))

        val entries = repository.entries().first()
        val message = assertIs<LiveEntry.Message>(entries[0])
        assertEquals("hithere", message.text)
        assertEquals("Alex", message.author?.nickname)
        assertEquals("B7B7", assertIs<LiveEntry.Joined>(entries[1]).author.nickname, "nothing visible: the suffix")
        assertEquals(2, entries.size, "whitespace-only text is dropped")
    }

    @Test
    fun nothingIsRecordedBeforeTheStart() = runTest {
        val repository = repository()
        runCurrent()
        source.events.tryEmit(LiveEvent.AreaChanged(1))
        source.events.tryEmit(LiveEvent.Message(alex, id(1), "early", null, now))
        runCurrent()
        assertEquals(emptyList(), repository.entries().first())
        repository.close()
    }

    /** Stops [before] and starts a new repository over the same database, as an app restart does. */
    private fun TestScope.restart(before: DefaultLiveRepository): DefaultLiveRepository {
        before.close()
        return started()
    }

    @Test
    fun aRestartInAQuietAreaKeepsTheHistory() = runTest {
        val first = started()
        area(1)
        receive(LiveEvent.Message(alex, id(1), "the last message", null, now))
        now += 10 * 60 * 1000
        advanceTimeBy(10 * 60 * 1000 + 1)

        val second = restart(first)
        area(1)

        assertEquals(1, second.entries().first().size, "never left: the in-area mark is a minute old at most")
        second.close()
    }

    @Test
    fun leftTenMinutesBeforeARestartThenReEntryClears() = runTest {
        val first = started()
        area(1)
        receive(LiveEvent.Message(alex, id(1), "old area", null, now))
        area(0)
        now += 10 * 60 * 1000

        val second = restart(first)
        area(1)

        assertEquals(emptyList(), second.entries().first())
        second.close()
    }

    @Test
    fun leftTwoMinutesBeforeARestartThenReEntryKeeps() = runTest {
        val first = started()
        area(1)
        receive(LiveEvent.Message(alex, id(1), "same area", null, now))
        area(0)
        now += 2 * 60 * 1000

        val second = restart(first)
        area(1)

        assertEquals(2, second.entries().first().size, "the message and the left line")
        second.close()
    }
}
