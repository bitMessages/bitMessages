package com.yet1other.bit.mesh.live

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.mesh.DefaultMeshRouter
import com.yet1other.bit.mesh.FakeCrypto
import com.yet1other.bit.mesh.FakeGate
import com.yet1other.bit.mesh.FakeIdentity
import com.yet1other.bit.mesh.FakeLinks
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.LiveVoice
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.mesh.wire.SignedBroadcast
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.SpeechWant
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** One phone with neighbors that the test plays: who has the floor, whom it asks, and what it takes and passes on. */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveVoiceRelayTest {
    private val me = FakeIdentity(1)
    private val anna = FakeIdentity(2)
    private val bob = FakeIdentity(3)
    private val links = FakeLinks(me.self)
    private val toAnna = links.ready(1, anna.self)
    private val toBob = links.ready(2, bob.self)
    private val heard = mutableListOf<Int>()
    private val random = Random(1)
    private val sound = ByteArray(LiveVoice.SOUND_SIZE)

    private class Phone(val test: TestScope, val router: DefaultMeshRouter) {
        val live = router.live
        val talk
            get() = live.floor.value.talk
    }

    private fun test(body: suspend Phone.() -> Unit) =
        runTest(UnconfinedTestDispatcher()) {
            val router =
                DefaultMeshRouter(
                    me.self,
                    links,
                    backgroundScope,
                    { currentTime },
                    { NOW + currentTime },
                    RandomBytes { random.nextBytes(it) },
                    me,
                    FakeCrypto,
                    FakeGate(),
                )
            backgroundScope.launch { router.live.sounds.collect { heard += it.number } }
            val phone = Phone(this, router)
            phone.from(toAnna, anna, Announce("anna", anna.noiseStaticKey, anna.signingKey, 1))
            phone.from(toBob, bob, Announce("bob", bob.noiseStaticKey, bob.signingKey, 1))
            links.sent.clear()
            phone.body()
        }

    private suspend fun Phone.from(
        link: LinkId,
        who: FakeIdentity,
        what: SignedBroadcast,
        hops: Int = 0,
        agoMs: Long = 0,
        signer: FakeIdentity = who,
    ) = links.deliver(link, packet(who, what, hops, NOW + test.currentTime - agoMs, signer))

    private fun packet(who: FakeIdentity, what: SignedBroadcast, hops: Int, at: Long, signer: FakeIdentity): ByteArray {
        val id = PacketId(random.nextLong())
        val packet = MeshPacket(what.type, 7, hops, false, false, at, id, who.self, null, what.encode(), null)
        return PacketCodec.encode(packet.withSignature(signer.sign(PacketCodec.signedBytes(packet))))
    }

    private fun sent(link: LinkId): List<LiveVoice> =
        links.sent
            .filter { it.link == link }
            .mapNotNull {
                (PacketCodec.decode(it.bytes) as Decoded.Ok).value.takeIf { p -> p.type == PacketType.LiveVoice }
            }
            .map { (LiveVoice.decode(it.payload) as Decoded.Ok).value }

    @Test
    fun aTalkTakesTheFloorAndGivesItBack() = test {
        from(toAnna, anna, LiveVoice.Start(5, LiveVoice.OPUS))
        val shown = assertNotNull(talk)
        assertEquals(anna.self, shown.speaker)
        assertTrue(shown.inReach && !shown.isMine)
        assertTrue(links.wantsSent.isEmpty(), "nobody listens here")

        from(toAnna, anna, LiveVoice.End(5))
        assertNull(talk)
        from(toAnna, anna, LiveVoice.Start(5, LiveVoice.OPUS))
        assertNull(talk, "an id counts once")
    }

    @Test
    fun whoListensAsksAndHearsEachPieceOnce() = test {
        live.listen(true)
        from(toAnna, anna, LiveVoice.Start(5, LiveVoice.OPUS))
        assertEquals(listOf(SpeechWant(toAnna, 5, true)), links.wantsSent)

        from(toAnna, anna, LiveVoice.Sound(5, 0, sound))
        from(toAnna, anna, LiveVoice.Sound(5, 0, sound))
        from(toAnna, anna, LiveVoice.Sound(5, 2, sound))
        from(toAnna, anna, LiveVoice.Sound(5, 1, sound))
        from(toBob, anna, LiveVoice.Sound(5, 3, sound), hops = 1)
        assertEquals(listOf(0, 2, 1), heard, "nothing twice, and nothing from a phone that we did not ask")

        live.listen(false)
        assertEquals(SpeechWant(toAnna, 5, false), links.wantsSent.last())
        from(toAnna, anna, LiveVoice.Sound(5, 4, sound))
        assertEquals(3, heard.size)
    }

    @Test
    fun withoutSoundItAsksTheNextNeighborAndKeepsTheOneThatAnswers() = test {
        live.listen(true)
        from(toAnna, anna, LiveVoice.Start(5, LiveVoice.OPUS))
        from(toAnna, anna, LiveVoice.Sound(5, 0, sound))
        test.advanceTimeBy(301)
        assertEquals(SpeechWant(toBob, 5, true), links.wantsSent.last())

        from(toBob, anna, LiveVoice.Sound(5, 1, sound), hops = 1)
        assertEquals(SpeechWant(toAnna, 5, false), links.wantsSent.last())
        assertEquals(listOf(0, 1), heard)
    }

    @Test
    fun aTalkThatNobodySendsIsOverForWhoListens() = test {
        live.listen(true)
        from(toAnna, anna, LiveVoice.Start(5, LiveVoice.OPUS))
        test.advanceTimeBy(9_000)
        assertNotNull(talk)
        test.advanceTimeBy(1_500)
        assertNull(talk)
    }

    @Test
    fun aTurnEndsByItself() = test {
        from(toAnna, anna, LiveVoice.Start(5, LiveVoice.OPUS))
        test.advanceTimeBy(62_000)
        assertNotNull(talk)
        test.advanceTimeBy(1_500)
        assertNull(talk)
    }

    @Test
    fun theSoundGoesOnToWhoAsked() = test {
        from(toAnna, anna, LiveVoice.Start(5, LiveVoice.OPUS))
        links.want(toBob, 5)
        assertEquals(listOf(SpeechWant(toAnna, 5, true)), links.wantsSent, "for the other one")

        from(toAnna, anna, LiveVoice.Sound(5, 0, sound))
        val frame = links.speech.single()
        assertEquals(toBob, frame.link)
        assertEquals(1, (PacketCodec.decode(frame.bytes) as Decoded.Ok).value.hops)
        assertTrue(heard.isEmpty())

        links.want(toBob, 5, on = false)
        assertEquals(SpeechWant(toAnna, 5, false), links.wantsSent.last())
    }

    @Test
    fun theThirdPhoneInARowDoesNotPassItOn() = test {
        live.listen(true)
        from(toAnna, bob, LiveVoice.Start(5, LiveVoice.OPUS), hops = 2)
        links.want(toBob, 5)
        from(toAnna, bob, LiveVoice.Sound(5, 0, sound), hops = 2)
        assertEquals(listOf(0), heard)
        assertTrue(links.speech.isEmpty())
    }

    @Test
    fun aTalkTooFarAwayIsShownAndNotAskedFor() = test {
        live.listen(true)
        from(toAnna, bob, LiveVoice.Start(5, LiveVoice.OPUS), hops = 3)
        assertFalse(assertNotNull(talk).inReach)
        assertTrue(links.wantsSent.isEmpty())
    }

    @Test
    fun wrongSignaturesAreNeitherHeardNorPassedOn() = test {
        live.listen(true)
        from(toAnna, anna, LiveVoice.Start(5, LiveVoice.OPUS))
        links.want(toBob, 5)
        repeat(5) { from(toAnna, anna, LiveVoice.Sound(5, it, sound), signer = bob) }
        assertTrue(heard.isEmpty() && links.speech.isEmpty())
        assertEquals(5, router.counters.value.liveSoundDrops)
        assertEquals(SpeechWant(toAnna, 5, false), links.wantsSent.last(), "it is asked no more")
        from(toAnna, anna, LiveVoice.Sound(5, 6, sound))
        assertTrue(heard.isEmpty())
    }

    @Test
    fun moreThanSoundNeedsIsDropped() = test {
        live.listen(true)
        from(toAnna, anna, LiveVoice.Start(5, LiveVoice.OPUS))
        repeat(40) { from(toAnna, anna, LiveVoice.Sound(5, it, sound)) }
        assertEquals(6, heard.size)
        test.advanceTimeBy(1_000)
        repeat(40) { from(toAnna, anna, LiveVoice.Sound(5, 40 + it, sound)) }
        assertEquals(12, heard.size)
    }

    @Test
    fun theOwnTalkGoesToAtMostFourThatAsk() = test {
        val more = (3L..6L).map { links.ready(it, FakeIdentity(10 + it.toInt()).self) }
        live.start()
        val mine = assertNotNull(talk)
        assertTrue(mine.isMine)
        assertEquals(1, sent(toAnna).filterIsInstance<LiveVoice.Start>().size)

        live.say(mine.id, sound)
        assertTrue(links.speech.isEmpty())
        (listOf(toAnna, toBob) + more).forEach { links.want(it, mine.id) }
        live.say(mine.id, sound)
        assertEquals(listOf(toAnna, toBob, more[0], more[1]), links.speech.map { it.link })

        live.end(mine.id)
        assertNull(talk)
        assertEquals(1, sent(toAnna).filterIsInstance<LiveVoice.End>().size)
        live.say(mine.id, sound)
        assertEquals(4, links.speech.size)
    }

    @Test
    fun aTurnHasAnEndAndAPauseFollows() = test {
        live.start()
        test.advanceTimeBy(60_001)
        assertNull(talk)
        live.start()
        assertNull(talk, "others go first")
        assertEquals(65_000, live.floor.value.freeAtMs)
        test.advanceTimeBy(5_000)
        live.start()
        assertNotNull(talk)
    }

    @Test
    fun whileSomebodySpeaksNobodyElseStarts() = test {
        from(toAnna, anna, LiveVoice.Start(5, LiveVoice.OPUS))
        live.start()
        assertEquals(5, talk?.id)
        assertTrue(sent(toBob).none { it.talkId != 5L })
    }

    @Test
    fun whoStartedEarlierTakesTheFloorFromUs() = test {
        live.start()
        val mine = assertNotNull(talk)
        from(toAnna, anna, LiveVoice.Start(5, LiveVoice.OPUS), agoMs = 4_000)
        assertEquals(5, talk?.id)
        assertEquals(listOf(mine.id), sent(toBob).filterIsInstance<LiveVoice.End>().map { it.talkId })

        from(toAnna, anna, LiveVoice.End(5))
        assertNull(talk, "the beaten one does not come back")
    }

    @Test
    fun aLaterStartDoesNotTakeTheFloor() = test {
        from(toAnna, anna, LiveVoice.Start(5, LiveVoice.OPUS))
        test.advanceTimeBy(3_000)
        from(toBob, bob, LiveVoice.Start(6, LiveVoice.OPUS))
        assertEquals(5, talk?.id)
    }

    @Test
    fun whoTalksWithoutPauseIsNotHeard() = test {
        from(toAnna, anna, LiveVoice.Start(5, LiveVoice.OPUS))
        test.advanceTimeBy(20_000)
        from(toAnna, anna, LiveVoice.End(5))
        test.advanceTimeBy(1_000)
        from(toAnna, anna, LiveVoice.Start(6, LiveVoice.OPUS))
        assertNull(talk)
        test.advanceTimeBy(4_000)
        from(toAnna, anna, LiveVoice.Start(7, LiveVoice.OPUS))
        assertEquals(7, talk?.id)
    }

    @Test
    fun aNewNeighborHearsOfTheTalkFromUs() = test {
        from(toAnna, anna, LiveVoice.Start(5, LiveVoice.OPUS))
        links.sent.clear()
        val late = links.ready(9, FakeIdentity(9).self)
        assertEquals(listOf(5L), sent(late).map { it.talkId })
        assertTrue(sent(toAnna).isEmpty())
    }

    @Test
    fun aLinkThatDropsTooMuchGetsNoMore() = test {
        live.start()
        val mine = assertNotNull(talk)
        links.want(toAnna, mine.id)
        links.want(toBob, mine.id)
        links.speechFull = setOf(toBob)
        repeat(60) {
            live.say(mine.id, sound)
            test.advanceTimeBy(60)
        }
        assertEquals(60, links.speech.count { it.link == toAnna })
        assertEquals(40, links.speech.count { it.link == toBob })
    }

    private companion object {
        const val NOW = 1_800_000_000_000L
    }
}
