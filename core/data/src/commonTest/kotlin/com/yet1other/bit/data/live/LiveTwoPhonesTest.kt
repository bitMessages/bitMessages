package com.yet1other.bit.data.live

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.domain.live.LiveEntry
import com.yet1other.bit.domain.live.LiveSendResult
import com.yet1other.bit.mesh.AnnounceGate
import com.yet1other.bit.mesh.DefaultMeshRouter
import com.yet1other.bit.mesh.MeshRouter
import com.yet1other.bit.mesh.MeshRouterFactory
import com.yet1other.bit.mesh.PacketSigner
import com.yet1other.bit.mesh.PacketVerifier
import com.yet1other.bit.messaging.runtime.DefaultMessaging
import com.yet1other.bit.protocol.SessionLayerFactory
import com.yet1other.bit.protocol.SessionManager
import com.yet1other.bit.testing.MemorySecretStore
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.LinkManagerFactory
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.link.DefaultLinkManager
import com.yet1other.bit.vault.DefaultKeyVault
import com.yet1other.bit.vault.IdentityKeys
import com.yet1other.bit.vault.KeyVaultResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** The Live area from one phone's repository to the other's: the real stack and databases on the simulated air. */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveTwoPhonesTest {

    private class Phone(val repository: DefaultLiveRepository, val fingerprint: ByteArray) {
        suspend fun inArea() = repository.area.first().inArea
        suspend fun texts() = repository.entries().first().filterIsInstance<LiveEntry.Message>()
    }

    private suspend fun TestScope.phone(name: String, nickname: String, air: SimAir, seed: Long): Phone {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher)
        val database = AppDatabase((inMemoryDatabaseDriverFactory().create(null) as DriverResult.Ok).driver)
        val daos = DatabaseDaos.create(database, dispatchers)
        val random = Random(seed).let { r -> RandomBytes { r.nextBytes(it) } }
        val clock = MonotonicClock { testScheduler.currentTime }
        val wall = WallClock { 1_800_000_000_000L + testScheduler.currentTime }
        val vault = DefaultKeyVault(MemorySecretStore())
        val keys = assertIs<KeyVaultResult.Present<IdentityKeys>>(vault.createIdentity()).value
        daos.identities.create(nickname, 0)
        val radio = air.radio(name)
        val messaging = DefaultMessaging(
            vault, daos.identities, daos.chats, daos.messages, daos.settings,
            linkManagers = LinkManagerFactory { self, scope -> DefaultLinkManager(self, radio, scope, clock, random) },
            routers = object : MeshRouterFactory {
                override fun create(self: PeerId, links: LinkManager, scope: CoroutineScope): MeshRouter = error("the runtime signs")
                override fun createSigned(
                    signer: PacketSigner,
                    verifier: PacketVerifier,
                    gate: AnnounceGate,
                    links: LinkManager,
                    scope: CoroutineScope,
                ): MeshRouter = DefaultMeshRouter(signer.self, links, scope, clock, wall, random, signer, verifier, gate)
            },
            sessions = SessionLayerFactory { own, mesh, scope -> SessionManager(own, mesh, scope, clock, random = random) },
            clock = clock,
            wall = wall,
            random = random,
            scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher),
            ownerDispatcher = { dispatcher },
        )
        val repository = DefaultLiveRepository(
            daos.live, MeshLiveSource(messaging.live), LiveRetention(daos.live, daos.settings), wall, random, dispatchers,
        )
        repository.start()
        messaging.start()
        return Phone(repository, keys.fingerprint)
    }

    private suspend fun TestScope.await(what: String, done: suspend () -> Boolean) {
        repeat(240) {
            if (done()) return
            advanceTimeBy(500)
            runCurrent()
        }
        error("timed out: $what")
    }

    /** ADR-055 §2: a nickname of an older build that was only a code. Without an announce others would drop the texts. */
    @Test
    fun aPhoneWithoutANameIsSeenByItsCodeAndItsTextsArrive() = runTest(timeout = 2.minutes) {
        val air = SimAir(backgroundScope, seed = 6) { testScheduler.currentTime }
        val a = phone("A", "#3F2A", air, seed = 11)
        val b = phone("B", "Nino", air, seed = 12)
        val code = a.fingerprint.toHex().take(4).uppercase()
        try {
            await("both in the area") { a.inArea() == 1 && b.inArea() == 1 }
            assertEquals(LiveSendResult.Sent, a.repository.send("anyone?", null))
            await("the text on B") { b.texts().isNotEmpty() }

            assertEquals("anyone?" to code, b.texts().single().let { it.text to it.author?.nickname })
            assertEquals(code, b.repository.entries().first().firstNotNullOf { it as? LiveEntry.Joined }.author.nickname)
        } finally {
            a.repository.close()
            b.repository.close()
        }
    }

    @Test
    fun aTextShowsOnceOnTheOtherPhoneWithItsAuthorAndALostLinkRefusesTheNextOne() = runTest(timeout = 2.minutes) {
        val air = SimAir(backgroundScope, seed = 5) { testScheduler.currentTime }
        val a = phone("A", "Alex", air, seed = 11)
        val b = phone("B", "Nino", air, seed = 12)
        try {
            await("both in the area") { a.inArea() == 1 && b.inArea() == 1 }

            assertEquals(LiveSendResult.Sent, a.repository.send(" power bank? ", null))
            await("the text on B") { b.texts().isNotEmpty() }
            val question = b.texts().single()
            assertEquals(LiveSendResult.Sent, b.repository.send("tent 4", question.key))
            await("the reply on A") { a.texts().size == 2 }
            advanceTimeBy(60_000)
            runCurrent()

            assertEquals("power bank?", question.text)
            assertEquals("Alex", question.author?.nickname)
            assertEquals(a.fingerprint.toHex().take(4).uppercase(), question.author?.fingerprintSuffix)
            val (own, reply) = a.texts()
            assertEquals(null, own.author)
            assertEquals(own.key, question.key, "one id on both phones")
            assertEquals("Nino", reply.author?.nickname)
            assertEquals(own.key, reply.replyTo)
            assertEquals(2, b.texts().size, "each text once")
            assertTrue(b.repository.entries().first().any { it is LiveEntry.Joined && it.author.nickname == "Alex" })

            air.setInRange("A", "B", false)
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(LiveSendResult.OutOfArea, a.repository.send("lost?", null))
            assertEquals(1, a.inArea(), "still counted for 10 s")
            assertEquals(2, a.texts().size, "nothing kept")
            await("A left the area") { a.inArea() == 0 }
        } finally {
            a.repository.close()
            b.repository.close()
        }
    }
}
