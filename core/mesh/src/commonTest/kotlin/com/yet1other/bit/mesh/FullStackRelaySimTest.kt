package com.yet1other.bit.mesh

import app.cash.sqldelight.async.coroutines.awaitAsList
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.messaging.LiveStreamEvent
import com.yet1other.bit.messaging.SendTextResult
import com.yet1other.bit.messaging.runtime.DefaultMessaging
import com.yet1other.bit.protocol.SessionLayer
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
import kotlinx.coroutines.launch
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
import kotlin.test.fail
import kotlin.time.Duration.Companion.minutes

/**
 * The app's own runtime ([DefaultMessaging]: announce schedule, Noise sessions, Outbox, receiver, database) with
 * [MeshPeerDirectory] in place of its one-hop directory, on the simulated air. Nothing tells a phone about another but
 * what comes over the mesh.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FullStackRelaySimTest {

    private class Phone(name: String, air: SimAir, private val test: TestScope, seed: Long) {
        private val dispatcher = StandardTestDispatcher(test.testScheduler)
        private val random = Random(seed)
        private val bytes = RandomBytes { random.nextBytes(it) }
        private val clock = MonotonicClock { test.testScheduler.currentTime }
        private val wall = WallClock { 1_800_000_000_000L + test.testScheduler.currentTime }
        private val database = AppDatabase((inMemoryDatabaseDriverFactory().create(null) as DriverResult.Ok).driver)
        private val daos = DatabaseDaos.create(database, AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher))
        private val store = MemorySecretStore()
        private val vault = DefaultKeyVault(store)
        private val scope = CoroutineScope(test.backgroundScope.coroutineContext + dispatcher)
        lateinit var directory: PeerDirectory
            private set
        val live = mutableListOf<String>()

        val runtime = DefaultMessaging(
            vault, daos.identities, daos.chats, daos.peers, daos.messages, daos.settings,
            linkManagers = LinkManagerFactory { self, s -> DefaultLinkManager(self, air.radio(name), s, clock, bytes) },
            routers = object : MeshRouterFactory {
                override fun create(self: PeerId, links: LinkManager, scope: CoroutineScope) = fail("the runtime signs")
                override fun createSigned(signer: PacketSigner, verifier: PacketVerifier, gate: AnnounceGate, links: LinkManager, scope: CoroutineScope) =
                    DefaultMeshRouter(signer.self, links, scope, clock, wall, bytes, signer, verifier, gate)
            },
            sessions = object : SessionLayerFactory {
                override fun create(identity: IdentityKeys, mesh: MeshRouter, scope: CoroutineScope) = fail("the runtime has a directory")
                override fun create(
                    identity: IdentityKeys, mesh: MeshRouter, scope: CoroutineScope, directory: PeerDirectory, known: (PeerId) -> Boolean,
                ): SessionLayer = SessionManager(identity, mesh, scope, clock, known = known, directory = directory, random = bytes)
            },
            clock, wall, bytes, scope,
            ownerDispatcher = { dispatcher },
            directories = { mesh, owner -> MeshPeerDirectory(mesh, owner, clock, wall).also { directory = it } },
        )

        init {
            test.backgroundScope.launch(dispatcher) {
                // Keys from the seed, so a run repeats: the PeerIds decide which link wins and who starts a handshake.
                store.put("identity.keys.v2", random.nextBytes(64).toHex())
                check(vault.identity() is KeyVaultResult.Present)
                daos.identities.create(name, avatarSeed = null, nowMs = 0)
            }
            test.backgroundScope.launch(dispatcher) {
                runtime.live.events.collect { if (it is LiveStreamEvent.Message) live += it.text }
            }
            test.runCurrent()
            runtime.start()
            test.runCurrent()
        }

        val self: PeerId get() = runtime.self!!
        fun sees(other: Phone): Reachability? = directory.reachability.value[other.self]
        suspend fun say(text: String) = check(runtime.live.broadcast(bytes.next(16), text))

        suspend fun send(to: Phone, text: String) {
            assertIs<SendTextResult.Committed>(runtime.sendText(daos.chats.ensurePrivateChat(to.self.toBytes(), 0), text))
        }

        private suspend fun rows() = database.messageQueries.allMessages().awaitAsList()
        suspend fun received(): List<String> = rows().filter { it.status == "RECEIVED" }.map { it.body }
        suspend fun status(text: String): String? = rows().firstOrNull { it.body == text && it.status != "RECEIVED" }?.status
    }

    private suspend fun TestScope.await(what: String, maxMs: Long, done: suspend () -> Boolean) {
        repeat((maxMs / 500).toInt()) {
            if (done()) return
            advanceTimeBy(500)
            runCurrent()
        }
        if (!done()) fail("timed out after $maxMs ms: $what")
    }

    private fun TestScope.phones(air: SimAir, count: Int, seed: Long): List<Phone> {
        for (a in 0 until count) for (b in 0 until a) air.setInRange("N$a", "N$b", a - b == 1)
        return List(count) { Phone("N$it", air, this, seed * 31 + it) }
    }

    @Test
    fun twoPhonesThatOnlySeeTheOneBetweenThemFindEachOtherAndExchangeTexts() = runTest(timeout = 5.minutes) {
        val (a, b, c) = phones(SimAir(backgroundScope, 41) { testScheduler.currentTime }, 3, 41)
        await("A and C know of each other", 30_000) { a.sees(c) == Reachability.ViaHops(1) && c.sees(a) == Reachability.ViaHops(1) }
        a.send(c, "hello C")
        c.send(a, "hello A")
        await("both delivered", 60_000) { a.status("hello C") == "DELIVERED" && c.status("hello A") == "DELIVERED" }
        repeat(5) {
            a.send(c, "a$it")
            c.send(a, "c$it")
            advanceTimeBy(1_000)
        }
        await("all delivered", 60_000) { (0 until 5).all { a.status("a$it") == "DELIVERED" && c.status("c$it") == "DELIVERED" } }
        assertEquals((List(5) { "a$it" } + "hello C").sorted(), c.received().sorted(), "each once")
        assertEquals((List(5) { "c$it" } + "hello A").sorted(), a.received().sorted())
        assertEquals(emptyList(), b.received(), "B only carries them")
        assertTrue(b.runtime.diagnostics().mesh.relayedPackets > 0)

        a.say("to everyone")
        await("the Live area over a hop", 5_000) { "to everyone" in c.live && "to everyone" in b.live }
    }

    @Test
    fun aTextToAPhoneThatIsAwayGoesOutWhenItComesBackBehindARelay() = runTest(timeout = 5.minutes) {
        val air = SimAir(backgroundScope, 43) { testScheduler.currentTime }
        val (a, _, c) = phones(air, 3, 43)
        await("A knows of C", 30_000) { a.sees(c) == Reachability.ViaHops(1) }
        air.setInRange("N1", "N2", false)
        await("C is gone for A", 240_000) { a.sees(c) is Reachability.OutOfRange }
        a.send(c, "while away")
        advanceTimeBy(120_000)
        assertEquals("QUEUED", a.status("while away"))
        air.setInRange("N1", "N2", true)
        await("delivered", 60_000) { a.status("while away") == "DELIVERED" }
        assertEquals(listOf("while away"), c.received())
    }

    @Test
    fun theEndsOfAChainOf7HopsFindEachOtherAndExchangeTexts() = runTest(timeout = 10.minutes) {
        val all = phones(SimAir(backgroundScope, 47) { testScheduler.currentTime }, 8, 47)
        val (a, b) = all.first() to all.last()
        await("the ends know of each other", 180_000) { a.sees(b) == Reachability.ViaHops(6) && b.sees(a) == Reachability.ViaHops(6) }
        a.send(b, "there")
        b.send(a, "back")
        await("delivered", 180_000) { a.status("there") == "DELIVERED" && b.status("back") == "DELIVERED" }
        assertEquals(listOf("there"), b.received())
        assertEquals(listOf("back"), a.received())
    }
}
