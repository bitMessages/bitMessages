package com.yet1other.bit.messaging.live

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.crypto.DefaultAvatar
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.identity.OwnProfile
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.mesh.AnnounceTiming
import com.yet1other.bit.mesh.DefaultMeshRouter
import com.yet1other.bit.protocol.IdentityPacketSigner
import com.yet1other.bit.protocol.IdentityPacketVerifier
import com.yet1other.bit.protocol.PinningAnnounceGate
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.transport.PeerId
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** The announce sequence (ADR-033 §2) and the schedule (§5). */
@OptIn(ExperimentalCoroutinesApi::class)
class AnnounceTest {
    private val keys = seededKeys(1)
    private var wallMs = AnnounceSequence.EPOCH_MS + 5_000_000

    private fun TestScope.settings(): SettingDao {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val database = AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver)
        return DatabaseDaos.create(
                database,
                AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher),
            )
            .settings
    }

    private fun sequence(settings: SettingDao) = AnnounceSequence(settings, WallClock { wallMs })

    @Test
    fun theSequenceStartsAtTheClockAndGrowsByOneWithinASecond() = runTest {
        val sequence = sequence(settings())

        assertEquals(listOf(5_000L, 5_001L, 5_002L), List(3) { sequence.next() })
        wallMs += 60_000
        assertEquals(5_060, sequence.next())
    }

    @Test
    fun theSequenceGrowsAcrossRestartsAndClockChanges() = runTest {
        val settings = settings()
        val before = List(3) { sequence(settings).next() }
        wallMs = 0 // the clock was set back to 1970
        val after = List(3) { sequence(settings).next() }
        wallMs = Long.MAX_VALUE // and past what 4 bytes hold
        val last = sequence(settings).next()

        val all = (before + after + last).map { assertNotNull(it) }
        assertEquals(all.sorted().distinct(), all, "strictly increasing")
    }

    @Test
    fun theSequenceIsStoredBeforeItIsHandedOut() = runTest {
        val settings = settings()
        val next = sequence(settings).next()
        assertEquals(next.toString(), settings.value(AnnounceSequence.KEY).first())
    }

    private class Phone(val links: FakeLinks, val own: MutableSharedFlow<OwnProfile?>, val schedule: AnnounceSchedule)

    private suspend fun TestScope.phone(settings: SettingDao, nickname: String? = "Kim"): Phone {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val links = FakeLinks(PeerId.of(keys.peerId))
        val random = Random(1)
        val mesh =
            DefaultMeshRouter(
                links.state.value.self,
                links,
                backgroundScope,
                MonotonicClock { testScheduler.currentTime },
                WallClock { wallMs },
                RandomBytes { random.nextBytes(it) },
                IdentityPacketSigner(keys),
                IdentityPacketVerifier,
                PinningAnnounceGate { false },
            )
        // Like a query: it emits again after a write that changed nothing.
        val own =
            MutableSharedFlow<OwnProfile?>(replay = 1).apply {
                emit(nickname?.let { OwnProfile(it, avatarSeed = null) })
            }
        val schedule = AnnounceSchedule(keys, mesh, links.links, own, sequence(settings))
        schedule.start(CoroutineScope(backgroundScope.coroutineContext + dispatcher))
        runCurrent()
        return Phone(links, own, schedule)
    }

    @Test
    fun everyNewOrReopenedLinkGetsAnAnnounceAtOnceOnThatLinkOnly() = runTest {
        val links = phone(settings()).links
        val first = links.ready(1, PeerId(10))
        runCurrent()
        assertEquals(listOf(first), links.announces().map { it.first })

        val second = links.ready(2, PeerId(20))
        runCurrent()
        assertEquals(listOf(first, second), links.announces().map { it.first })

        // The same neighbor again on a new link, with no sample of the links in between.
        links.gone(first)
        val reopened = links.ready(3, PeerId(10))
        runCurrent()
        assertEquals(listOf(first, second, reopened), links.announces().map { it.first })
        val seqs = links.announces().map { it.second.announceSeq }
        assertEquals(seqs.sorted().distinct(), seqs, "each one higher, or the neighbor takes it for a duplicate")
    }

    @Test
    fun everyIntervalAllLinksGetOneAnnounce() = runTest {
        val links = phone(settings()).links
        val ready = listOf(links.ready(1, PeerId(10)), links.ready(2, PeerId(20)))
        runCurrent()
        links.sent.clear()

        advanceTimeBy(AnnounceTiming.ANNOUNCE_INTERVAL_MS * 3 + 1)

        assertEquals(List(3) { ready }.flatten(), links.announces().map { it.first })
        assertEquals(3, links.announces().map { it.second.announceSeq }.distinct().size)
    }

    @Test
    fun aNewNicknameGoesOutAtOnceWithAHigherSequence() = runTest {
        val phone = phone(settings())
        phone.links.ready(1, PeerId(10))
        runCurrent()
        phone.own.emit(OwnProfile("Kim 2", null))
        runCurrent()

        val (before, after) = phone.links.announces().map { it.second }
        assertEquals(listOf("Kim", "Kim 2"), listOf(before.nickname, after.nickname))
        assertTrue(after.announceSeq > before.announceSeq)
    }

    /** ADR-055 §2: "#" belongs to the code. An older build stored such a name, and the phone must stay visible. */
    @Test
    fun aStoredNicknameThatIsNoLongerAllowedIsAnnouncedRepaired() = runTest {
        for ((stored, announced) in
            mapOf("C#" to "C", "Kim #3F2A" to "Kim", "\uFF2Bim" to "Kim", "#3F2A" to "#", "#" to "#")) {
            val phone = phone(settings(), nickname = stored)
            phone.links.ready(1, PeerId(10))
            runCurrent()
            assertEquals(listOf(announced), phone.links.announces().map { it.second.nickname })
        }
    }

    @Test
    fun theDefaultAvatarOfTheKeyGoesOutWhileNothingIsChosen() = runTest {
        val phone = phone(settings())
        phone.links.ready(1, PeerId(10))
        advanceTimeBy(AnnounceTiming.ANNOUNCE_INTERVAL_MS + 1)

        val default = DefaultAvatar.seed(PeerId.of(keys.peerId).value)
        assertEquals(
            listOf(default, default),
            phone.links.announces().map { it.second.avatarSeed },
            "a new link and the interval",
        )
    }

    @Test
    fun aNewAvatarGoesOutAtOnceWithAHigherSequence() = runTest {
        val phone = phone(settings())
        phone.links.ready(1, PeerId(10))
        runCurrent()
        repeat(2) { // the second write changes nothing
            phone.own.emit(OwnProfile("Kim", 0x100501))
            runCurrent()
        }

        val (before, after) = phone.links.announces().map { it.second }
        assertEquals(listOf("Kim", "Kim"), listOf(before.nickname, after.nickname))
        assertEquals(0x100501, after.avatarSeed)
        assertTrue(after.announceSeq > before.announceSeq)
        assertEquals(2, phone.links.announces().size, "one announce for one change")
    }

    @Test
    fun aNicknameAndAnAvatarChangedTogetherAreOneAnnounce() = runTest {
        val phone = phone(settings())
        phone.links.ready(1, PeerId(10))
        runCurrent()
        phone.links.sent.clear()
        phone.own.emit(OwnProfile("Kim 2", 0x200012))
        runCurrent()

        val announce = phone.links.announces().single().second
        assertEquals("Kim 2" to 0x200012, announce.nickname to announce.avatarSeed)
    }

    @Test
    fun aRestartedPhoneAnnouncesWithAHigherSequence() = runTest {
        val settings = settings()
        val before = phone(settings).links.also { it.ready(1, PeerId(10)) }
        runCurrent()
        wallMs -= 3_600_000
        val after = phone(settings).links.also { it.ready(1, PeerId(10)) }
        runCurrent()

        assertTrue(after.announces().single().second.announceSeq > before.announces().single().second.announceSeq)
    }

    @Test
    fun nothingIsAnnouncedOrStoredWithoutALinkOrANickname() = runTest {
        val settings = settings()
        val phone = phone(settings, nickname = null)
        advanceTimeBy(AnnounceTiming.ANNOUNCE_INTERVAL_MS + 1)
        phone.links.ready(1, PeerId(10))
        runCurrent()
        assertEquals(emptyList(), phone.links.announces())
        assertEquals(null, settings.value(AnnounceSequence.KEY).first())

        phone.own.emit(OwnProfile("Kim", null))
        runCurrent()
        assertEquals(1, phone.links.announces().size, "the name came after the link")
    }

    /** The `setting` table whose writes fail while [broken]. */
    private class FailingSettings(private val real: SettingDao) : SettingDao by real {
        var broken = true

        override suspend fun put(key: String, value: String) =
            if (broken) throw Exception("[SQLITE_FULL]") else real.put(key, value)
    }

    @Test
    fun anAnnounceWhoseSequenceWasNotStoredIsNotSent() = runTest {
        val settings = FailingSettings(settings())
        val phone = phone(settings)
        val links = phone.links
        links.ready(1, PeerId(10))
        runCurrent()
        advanceTimeBy(AnnounceTiming.ANNOUNCE_INTERVAL_MS + 1)
        assertEquals(emptyList(), links.announces())
        assertEquals(2, phone.schedule.failed)

        settings.broken = false
        advanceTimeBy(AnnounceTiming.ANNOUNCE_INTERVAL_MS)
        val sent = links.announces().single().second
        assertEquals(
            settings.value(AnnounceSequence.KEY).first(),
            sent.announceSeq.toString(),
            "the next interval sends",
        )
    }

    @Test
    fun theLastSequenceAndADamagedRowSendNothingAndDoNotThrow() = runTest {
        for (row in listOf("4294967295", "4294967296", "-5", "", "abc")) {
            val settings = settings()
            settings.put(AnnounceSequence.KEY, row)
            val phone = phone(settings)
            phone.links.ready(1, PeerId(10))
            runCurrent()
            phone.own.emit(OwnProfile("Kim 2", null))
            advanceTimeBy(AnnounceTiming.ANNOUNCE_INTERVAL_MS + 1)

            assertEquals(emptyList(), phone.links.announces(), "row '$row'")
            assertEquals(3, phone.schedule.failed, "link, nickname and interval; row '$row'")
            assertEquals(row, settings.value(AnnounceSequence.KEY).first(), "left as it was")
        }
    }

    @Test
    fun theLastSequenceIsUsedOnce() = runTest {
        val settings = settings()
        settings.put(AnnounceSequence.KEY, "4294967294")
        val phone = phone(settings)
        phone.links.ready(1, PeerId(10))
        runCurrent()
        advanceTimeBy(AnnounceTiming.ANNOUNCE_INTERVAL_MS + 1)

        assertEquals(listOf(4_294_967_295L), phone.links.announces().map { it.second.announceSeq })
        assertEquals(1, phone.schedule.failed)
    }
}
