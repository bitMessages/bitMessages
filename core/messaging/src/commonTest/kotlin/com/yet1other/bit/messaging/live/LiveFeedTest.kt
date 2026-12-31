package com.yet1other.bit.messaging.live

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.ProvenPeer
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.mesh.DefaultMeshRouter
import com.yet1other.bit.mesh.MeshCounters
import com.yet1other.bit.mesh.Reachability
import com.yet1other.bit.mesh.wire.BroadcastSeenSet
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.messaging.model.LiveAround
import com.yet1other.bit.messaging.model.LiveStreamEvent
import com.yet1other.bit.protocol.IdentityPacketSigner
import com.yet1other.bit.protocol.IdentityPacketVerifier
import com.yet1other.bit.protocol.PinningAnnounceGate
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.link.LinkManagerState
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** [LiveFeed] and [KnownPeers] over the real router, the real signatures and fake links. */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveFeedTest {
    private val own = seededKeys(1)

    private inner class Phone(
        val test: TestScope,
        known: KnownPeers? = null,
        seen: BroadcastSeenSet = BroadcastSeenSet(),
    ) {
        /** How far the clock of this phone is off. */
        var clockOffsetMs = 0L

        private val dispatcher = StandardTestDispatcher(test.testScheduler)
        private val random = Random(1)
        val links = FakeLinks(PeerId.of(own.peerId))
        val router =
            DefaultMeshRouter(
                links.state.value.self,
                links,
                CoroutineScope(test.backgroundScope.coroutineContext + dispatcher),
                MonotonicClock { test.testScheduler.currentTime },
                WallClock { test.wall() + clockOffsetMs },
                RandomBytes { random.nextBytes(it) },
                IdentityPacketSigner(own),
                IdentityPacketVerifier,
                PinningAnnounceGate { known?.contains(it) == true },
                seen,
            )
        val feed = LiveFeed(MonotonicClock { test.testScheduler.currentTime })
        val events = mutableListOf<LiveStreamEvent>()
        val reach = MutableStateFlow(emptyMap<PeerId, Reachability>())

        fun start() = feed.start(test.backgroundScope, dispatcher, router, links.links, links.state, reach)

        fun collect(each: suspend (LiveStreamEvent) -> Unit = {}) {
            test.backgroundScope.launch(dispatcher, CoroutineStart.UNDISPATCHED) {
                feed.events.collect {
                    each(it)
                    events += it
                }
            }
        }

        fun started() = apply {
            collect()
            start()
            test.runCurrent()
        }

        fun shown(): List<String> = events.map {
            when (it) {
                is LiveStreamEvent.AreaChanged -> "area ${it.inArea}"
                is LiveStreamEvent.Joined -> "joined ${it.sender.nickname}"
                is LiveStreamEvent.Message -> "${it.sender.nickname}: ${it.text}"
            }
        }
    }

    private fun TestScope.wall() = 1_800_000_000_000L + testScheduler.currentTime

    private fun TestScope.remote(seed: Int) = Remote(seed) { wall() }

    private fun live(n: Int, text: String, replyTo: ByteArray? = null) =
        LiveMessage(ByteArray(16) { n.toByte() }, text, replyTo)

    private fun TestScope.wait(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    /** A clock 3 h ahead: each side drops what the other one sends, and both say so. */
    @Test
    fun twoPhonesWithClocksFarApartBothGetTheHint() = runTest {
        val right = Phone(this).started()
        val wrong = Phone(this).apply { clockOffsetMs = THREE_HOURS }.started()
        val alex = remote(2)
        val nino = Remote(3) { wall() + wrong.clockOffsetMs }
        val atRight = right.links.ready(1, nino.peer)
        val atWrong = wrong.links.ready(1, alex.peer)
        right.links.deliver(atRight, nino.announce())
        wrong.links.deliver(atWrong, alex.announce())
        runCurrent()
        assertFalse(right.feed.around.value.clockDiffers, "announces of others may still be on the way")

        wait(LiveFeed.CLOCK_SETTLE_MS)
        assertEquals(LiveAround(0, 0, true, clockDiffers = true), right.feed.around.value)
        assertEquals(LiveAround(0, 0, true, clockDiffers = true), wrong.feed.around.value)

        // Set right: the next announces are taken, and the hint is gone at once. It does not come back with the loss.
        wrong.clockOffsetMs = 0
        right.links.deliver(atRight, nino.announce())
        wrong.links.deliver(atWrong, alex.announce())
        runCurrent()
        assertEquals(LiveAround(1, 0, true), right.feed.around.value)
        assertEquals(LiveAround(1, 0, true), wrong.feed.around.value)
        right.links.gone(atRight)
        wait(LiveFeed.LEFT_AFTER_MS + 1)
        assertEquals(LiveAround(0, 0, true), right.feed.around.value)
    }

    @Test
    fun aWrongClockBesideARightOneNeverRaisesTheHint() = runTest {
        val phone = Phone(this)
        val seen = mutableListOf<LiveAround>()
        backgroundScope.launch { phone.feed.around.collect { seen += it } }
        phone.started()
        val alex = remote(2)
        val nino = Remote(3) { wall() + THREE_HOURS }
        val wrong = phone.links.ready(1, nino.peer)
        phone.links.deliver(wrong, nino.announce())
        runCurrent()
        val right = phone.links.ready(2, alex.peer)
        phone.links.deliver(right, alex.announce())
        repeat(5) {
            wait(30_000)
            phone.links.deliver(wrong, nino.announce())
        }
        wait(LiveFeed.CLOCK_HINT_MS)
        assertTrue(seen.none { it.clockDiffers }, "$seen")

        // Somebody is reached through others only: no hint either.
        phone.links.gone(right)
        phone.reach.value = mapOf(alex.peer to Reachability.ViaHops(1))
        wait(LiveFeed.LEFT_AFTER_MS + 1)
        phone.links.deliver(wrong, nino.announce())
        wait(LiveFeed.CLOCK_SETTLE_MS)
        assertEquals(LiveAround(0, 1, true), phone.feed.around.value)
    }

    @Test
    fun theHintEndsByItselfWithBluetoothOffAndWithTheMesh() = runTest {
        val phone = Phone(this).started()
        val nino = Remote(3) { wall() + THREE_HOURS }
        val link = phone.links.ready(1, nino.peer)
        suspend fun turnedAway(on: LinkId) {
            phone.links.deliver(on, nino.announce())
            wait(LiveFeed.CLOCK_SETTLE_MS)
            assertTrue(phone.feed.around.value.clockDiffers)
        }
        turnedAway(link)
        wait(LiveFeed.CLOCK_HINT_MS - LiveFeed.CLOCK_SETTLE_MS - 1)
        assertTrue(phone.feed.around.value.clockDiffers)
        wait(1)
        assertFalse(phone.feed.around.value.clockDiffers, "2 min after the last drop")

        turnedAway(link)
        phone.links.bluetooth(on = false)
        runCurrent()
        assertFalse(phone.feed.around.value.clockDiffers)
        phone.links.bluetooth(on = true)
        wait(LiveFeed.CLOCK_SETTLE_MS)
        assertFalse(phone.feed.around.value.clockDiffers, "the drop from before Bluetooth went off")

        turnedAway(phone.links.ready(2, nino.peer))
        phone.feed.stop()
        assertEquals(LiveAround(), phone.feed.around.value)
    }

    @Test
    fun startReturnsSubscribedToTheSource() = runTest {
        // As DefaultLiveAreaRepository.start() does over its adapter: undispatched, with only a map in between.
        val phone = Phone(this)
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            phone.feed.events.map { it }.filter { true }.collect { phone.events += it }
        }
        assertEquals(1, phone.feed.subscriptions.value, "subscribed before launch returned")

        // The feed is subscribed to the mesh when its start() returns: nothing ran in between.
        val alex = remote(2)
        phone.start()
        val link = phone.links.ready(1, alex.peer)
        launch { phone.links.deliver(link, alex.announce()) }
        runCurrent()
        assertEquals(listOf("area 1", "joined Alex"), phone.shown(), "the first event is there")
    }

    @Test
    fun aPeerIsCountedBeforeItsMessageAndNamedFromItsAnnounce() = runTest {
        val phone = Phone(this).started()
        val alex = remote(2)
        // The link, the announce and the message before anyone runs: the links flow is collected last.
        val link = phone.links.ready(1, alex.peer)
        launch {
            phone.links.deliver(link, alex.announce())
            phone.links.deliver(link, alex.frame(live(1, "hi", replyTo = ByteArray(16) { 9 })))
        }
        runCurrent()

        assertEquals(listOf("area 1", "joined Alex", "Alex: hi"), phone.shown())
        val message = phone.events.last() as LiveStreamEvent.Message
        assertContentEquals(alex.keys.fingerprint.copyOf(16), message.sender.fingerprint)
        assertContentEquals(ByteArray(16) { 1 }, message.messageId)
        assertContentEquals(ByteArray(16) { 9 }, message.replyTo)
        assertEquals(wall(), message.sentAtMs)
    }

    /** Nobody is counted twice, also not while the area still counts a phone whose link has just gone. */
    @Test
    fun aPeerIsEitherInTheAreaOrOverOthers() = runTest {
        val phone = Phone(this).started()
        val seen = mutableListOf<Int>()
        backgroundScope.launch { phone.feed.around.map { it.overOthers }.distinctUntilChanged().collect { seen += it } }
        val alex = remote(2)
        val far = PeerId.of(ByteArray(8) { 9 })
        val link = phone.links.ready(1, alex.peer)
        phone.reach.value = mapOf(alex.peer to Reachability.Nearby, far to Reachability.OutOfRange(1))
        phone.links.deliver(link, alex.announce())
        runCurrent()
        assertEquals(0, phone.feed.around.value.overOthers)

        phone.links.gone(link)
        phone.reach.value = mapOf(alex.peer to Reachability.ViaHops(1), far to Reachability.ViaHops(3))
        runCurrent()
        assertEquals("area 1", phone.shown().last { it.startsWith("area") })
        assertEquals(1, phone.feed.around.value.overOthers, "only the far one: Alex is still counted in the area")
        advanceTimeBy(LiveFeed.LEFT_AFTER_MS + 1)
        assertEquals("area 0", phone.shown().last())
        assertEquals(2, phone.feed.around.value.overOthers)
        phone.reach.value = mapOf(alex.peer to Reachability.ViaHops(2), far to Reachability.ViaHops(4))
        runCurrent()

        phone.links.ready(2, alex.peer).let { phone.links.deliver(it, alex.announce()) }
        phone.reach.value = mapOf(alex.peer to Reachability.Nearby, far to Reachability.ViaHops(4))
        runCurrent()
        assertEquals("area 1", phone.shown().last { it.startsWith("area") })
        assertEquals(listOf(0, 1, 2, 1), seen, "and nothing when only the way changes")

        phone.feed.stop()
        assertEquals(0, phone.feed.around.value.overOthers, "no mesh")
    }

    /**
     * Every value there is, from the start with Bluetooth off to a stop: on never stands beside who was there before.
     */
    @Test
    fun nobodyOfBeforeIsCountedOnceBluetoothWasOff() = runTest {
        val phone = Phone(this)
        phone.links.state.value = LinkManagerState(phone.links.state.value.self)
        val seen = mutableListOf<LiveAround>()
        backgroundScope.launch { phone.feed.around.collect { seen += it } }
        phone.started()
        assertEquals(listOf(LiveAround()), seen, "the radio has not said it")
        phone.links.bluetooth(on = false)
        runCurrent()
        phone.links.bluetooth(on = true)
        runCurrent()
        assertEquals(listOf(LiveAround(0, 0, false), LiveAround(0, 0, true)), seen.drop(1))

        val alex = remote(2)
        val nino = remote(3)
        val far = PeerId.of(ByteArray(8) { 9 })
        suspend fun comes(id: Long, who: Remote) {
            phone.links.deliver(phone.links.ready(id, who.peer), who.announce())
            runCurrent()
        }
        comes(1, alex)
        comes(2, nino)
        phone.reach.value =
            mapOf(alex.peer to Reachability.Nearby, nino.peer to Reachability.Nearby, far to Reachability.ViaHops(1))
        runCurrent()
        assertEquals(LiveAround(2, 1, true), seen.last())

        for ((id, seenByUs) in listOf(3L to true, 4L to false)) {
            seen.clear()
            phone.links.bluetooth(on = false)
            // Off and on before anyone looked is off all the same.
            if (seenByUs) runCurrent()
            phone.links.bluetooth(on = true)
            runCurrent()
            assertEquals(
                listOf(LiveAround(0, 0, false), LiveAround(0, 0, true)).filter { seenByUs || it.bluetoothOn == true },
                seen,
            )
            assertEquals("area 2", phone.shown().last { it.startsWith("area") }, "the chat keeps them for its 10 s")

            phone.links.ready(id, alex.peer)
            runCurrent()
            assertEquals(LiveAround(1, 1, true), seen.last(), "back with the link, without a new announce")
            phone.links.ready(id + 10, nino.peer)
            runCurrent()
            assertEquals(LiveAround(2, 1, true), seen.last())
        }

        phone.links.bluetooth(on = false)
        advanceTimeBy(LiveFeed.LEFT_AFTER_MS + 1)
        assertEquals("area 0", phone.shown().last())
        phone.links.bluetooth(on = true)
        comes(20, alex)
        assertEquals(LiveAround(1, 1, true), seen.last())
        phone.feed.stop()
        runCurrent()
        assertEquals(LiveAround(), seen.last(), "no mesh: nobody, and Bluetooth is not known")
    }

    /** One link lost is no Bluetooth that went off. */
    @Test
    fun aShortLossOfALinkIsNotShown() = runTest {
        val (phone, _, link) = inAreaOverOneLink()
        phone.links.gone(link)
        advanceTimeBy(LiveFeed.LEFT_AFTER_MS - 1)
        assertEquals(LiveAround(1, 0, true), phone.feed.around.value)
        advanceTimeBy(2)
        assertEquals(LiveAround(0, 0, true), phone.feed.around.value)
    }

    @Test
    fun leavingAndComingBackJoinsAgainWithTheNextAnnounce() = runTest {
        val phone = Phone(this).started()
        val alex = remote(2)
        val first = phone.links.ready(1, alex.peer)
        phone.links.deliver(first, alex.announce())
        runCurrent()
        phone.links.gone(first)
        advanceTimeBy(LiveFeed.LEFT_AFTER_MS + 1)
        val second = phone.links.ready(2, alex.peer)
        runCurrent()
        assertEquals(listOf("area 1", "joined Alex", "area 0"), phone.shown(), "a link alone does not count")
        phone.links.deliver(second, alex.announce("Alexa"))
        runCurrent()

        assertEquals(listOf("area 1", "joined Alexa"), phone.shown().drop(3))
    }

    @Test
    fun aSecondLinkToTheSamePeerCountsOnce() = runTest {
        val phone = Phone(this).started()
        val alex = remote(2)
        val first = phone.links.ready(1, alex.peer)
        phone.links.deliver(first, alex.announce())
        phone.links.deliver(phone.links.ready(2, alex.peer), alex.announce())
        runCurrent()
        phone.links.gone(first)
        advanceTimeBy(LiveFeed.LEFT_AFTER_MS * 3)

        assertEquals(listOf("area 1", "joined Alex"), phone.shown())
    }

    private suspend fun TestScope.inAreaOverOneLink(): Triple<Phone, Remote, LinkId> {
        val phone = Phone(this).started()
        val alex = remote(2)
        val link = phone.links.ready(1, alex.peer)
        phone.links.deliver(link, alex.announce())
        runCurrent()
        phone.events.clear()
        return Triple(phone, alex, link)
    }

    @Test
    fun aPeerLeftOnlyAfterTheGrace() = runTest {
        val (phone, _, link) = inAreaOverOneLink()
        phone.links.gone(link)
        advanceTimeBy(LiveFeed.LEFT_AFTER_MS)
        assertEquals(emptyList(), phone.shown(), "just before")
        runCurrent()
        assertEquals(listOf("area 0"), phone.shown())
    }

    @Test
    fun aLinkBackWithinTheGraceShowsNothing() = runTest {
        val (phone, alex, link) = inAreaOverOneLink()
        phone.links.gone(link)
        advanceTimeBy(LiveFeed.LEFT_AFTER_MS - 1)
        val back = phone.links.ready(2, alex.peer)
        runCurrent()
        phone.links.deliver(back, alex.announce())
        advanceTimeBy(LiveFeed.LEFT_AFTER_MS * 3)
        assertEquals(emptyList(), phone.shown())

        phone.links.gone(back)
        advanceTimeBy(LiveFeed.LEFT_AFTER_MS)
        assertEquals(emptyList(), phone.shown(), "the next loss has its own whole grace")
        runCurrent()
        assertEquals(listOf("area 0"), phone.shown())
    }

    @Test
    fun aDuplicateLinkThatClosesBeforeItsReplacementIsReadyShowsNothing() = runTest {
        val (phone, alex, link) = inAreaOverOneLink()
        phone.links.gone(link)
        runCurrent()
        assertEquals(emptyMap(), phone.links.links.value.toMap())
        advanceTimeBy(40)
        phone.links.ready(2, alex.peer)
        advanceTimeBy(LiveFeed.LEFT_AFTER_MS * 3)
        assertEquals(emptyList(), phone.shown())
    }

    @Test
    fun anAnnounceOfAPeerWithoutALinkIsNotCounted() = runTest {
        val phone = Phone(this).started()
        val link = phone.links.ready(1, remote(2).peer)
        phone.links.deliver(link, remote(3).announce("Sam"))
        runCurrent()

        assertEquals(emptyList(), phone.shown())
    }

    @Test
    fun aSlowCollectorWithinTheCapsLosesNothingAndKeepsTheOrder() = runTest {
        val phone = Phone(this)
        phone.collect { delay(50) }
        phone.start()
        runCurrent()
        val alex = remote(2)
        val link = phone.links.ready(1, alex.peer)
        val texts = (1..32).map { "text $it" }
        phone.links.deliver(link, alex.announce())
        texts.forEachIndexed { i, text -> phone.links.deliver(link, alex.frame(live(i, text))) }
        testScheduler.advanceTimeBy(60_000)

        assertEquals(listOf("area 1", "joined Alex") + texts.map { "Alex: $it" }, phone.shown())
        assertEquals(0, phone.feed.textsDropped)
    }

    @Test
    fun aHungCollectorNeverHoldsUpTheMeshAndOnlyTextsOverTheCapsAreDropped() = runTest {
        val phone = Phone(this)
        val hung = CompletableDeferred<Unit>()
        phone.collect { hung.await() }
        phone.start()
        runCurrent()
        val flooder = remote(2)
        val kim = remote(3)
        val link = phone.links.ready(1, flooder.peer)
        val second = phone.links.ready(2, kim.peer)
        // Far more frames than the buffers of the mesh hold; the last one is still read.
        val feeding = launch {
            phone.links.deliver(link, flooder.announce("Flood"))
            for (i in 1..500) phone.links.deliver(link, flooder.frame(live(i, "f$i")))
            phone.links.deliver(second, kim.announce("Kim"))
            for (i in 1..10) phone.links.deliver(second, kim.frame(live(i, "k$i")))
        }
        runCurrent()
        assertTrue(feeding.isCompleted, "the mesh took every frame")
        assertEquals(512, phone.router.counters.value.packetsIn)
        assertEquals(468, phone.feed.textsDropped)

        hung.complete(Unit)
        runCurrent()
        assertEquals(
            listOf("area 1", "joined Flood") +
                (1..32).map { "Flood: f$it" } +
                listOf("area 2", "joined Kim") +
                (1..10).map { "Kim: k$it" },
            phone.shown(),
        )
    }

    @Test
    fun aBroadcastIsSignedAndGoesToEveryLink() = runTest {
        val phone = Phone(this)
        assertFalse(phone.feed.broadcast(ByteArray(16), "hi"), "the runtime does not run")
        phone.started()
        assertFalse(phone.feed.broadcast(ByteArray(16), "hi"), "no link")
        val links = listOf(phone.links.ready(1, PeerId(10)), phone.links.ready(2, PeerId(20)))

        assertTrue(phone.feed.broadcast(ByteArray(16) { 5 }, "hi", replyTo = ByteArray(16) { 6 }))

        assertEquals(links, phone.links.sent.map { it.first })
        val packet = phone.links.sent.last().second
        assertTrue(
            IdentityPacketVerifier.verify(
                own.signing.publicKey,
                PacketCodec.signedBytes(packet),
                packet.signature!!,
            ),
        )
        assertContentEquals(LiveMessage(ByteArray(16) { 5 }, "hi", ByteArray(16) { 6 }).encode(), packet.payload)
        assertFailsWith<IllegalArgumentException> { phone.feed.broadcast(ByteArray(16), "a".repeat(501)) }
        assertFailsWith<IllegalArgumentException> { phone.feed.broadcast(ByteArray(15), "hi") }
        assertEquals(2, phone.links.sent.size)
    }

    /**
     * A flood of throwaway identities fills the seen-set; then [late] appears, and the flood goes on. The newest
     * first-seen sender is evicted first, so only `isKnownPeer` protects it. Returns the router's counters after a
     * replay of the first packet of [late].
     */
    private suspend fun TestScope.replayAfterFlood(known: Boolean, verified: Boolean = false): MeshCounters {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val database = AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver)
        val daos =
            DatabaseDaos.create(
                database,
                AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher),
            )
        val late = remote(500)
        val id = late.keys.peerId
        val chat = daos.chats.ensurePrivateChat(id, 0)
        if (known) daos.messages.insertOutgoing(NewOutgoing(ByteArray(16), chat, id, "hi", 0, 1, MessageStatus.QUEUED))
        if (verified) {
            daos.chats.recordPeer(
                ProvenPeer(id, late.keys.fingerprint, late.keys.noiseStatic.publicKey, late.keys.signing.publicKey),
                0,
            )
            check(daos.verified.verify(id, late.keys.fingerprint, 0))
        }
        val peers =
            KnownPeers(daos.chats).also { known ->
                known.load()
                known.setVerified(daos.verified.ids().mapTo(HashSet()) { PeerId.of(it) })
            }
        val phone = Phone(this, peers, BroadcastSeenSet(capacity = 8, perSender = 4)).started()
        val link = phone.links.ready(1, PeerId(99))
        for (seed in 100..120) phone.links.deliver(link, remote(seed).announce("x"))
        val first = late.announce("Late")
        phone.links.deliver(link, first)
        for (seed in 121..140) phone.links.deliver(link, remote(seed).announce("x"))
        runCurrent()
        assertTrue(phone.router.counters.value.broadcastSendersEvicted > 20, "the flood did evict")
        val before = phone.router.counters.value
        phone.links.deliver(link, first)
        runCurrent()
        val after = phone.router.counters.value
        return after.copy(
            broadcastDedupDrops = after.broadcastDedupDrops - before.broadcastDedupDrops,
            evictedReplayDrops = after.evictedReplayDrops - before.evictedReplayDrops,
        )
    }

    @Test
    fun aVerifiedPeerIsKnownWithoutAMessage() = runTest {
        assertEquals(0, replayAfterFlood(known = false, verified = true).evictedReplayDrops)
    }

    @Test
    fun aKnownPeerThatAppearsAfterAFloodIsNotEvicted() = runTest {
        val counters = replayAfterFlood(known = true)
        assertEquals(1, counters.broadcastDedupDrops, "its entry is still in the seen-set")
        assertEquals(0, counters.evictedReplayDrops)
    }

    @Test
    fun anUnknownPeerThatAppearsAfterAFloodIsEvicted() = runTest {
        // The control of the test above: the chat row alone does not protect.
        val counters = replayAfterFlood(known = false)
        assertEquals(0, counters.broadcastDedupDrops)
        assertEquals(1, counters.evictedReplayDrops, "evicted whole; its mark refuses the replay")
    }

    private companion object {
        const val THREE_HOURS = 3 * 60 * 60_000L
    }
}
