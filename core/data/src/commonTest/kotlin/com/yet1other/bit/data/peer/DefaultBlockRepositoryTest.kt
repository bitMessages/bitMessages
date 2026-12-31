package com.yet1other.bit.data.peer

import app.cash.turbine.test
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.peer.AnnouncedPeer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.messaging.PeerBlocks
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.transport.PeerId as TransportPeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest

/** Over a real database, on the JVM and on iOS. */
class DefaultBlockRepositoryTest {
    private val alex = PeerId(0x3F2A_9C1E_77B0_D45A)
    private val stranger = PeerId(0x0102_0304_0506_0708)

    @Test
    fun theNewestBlockIsFirstAsThePersonIsKnownNow() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher)
        val daos =
            DatabaseDaos.create(
                AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver),
                dispatchers,
            )
        var now = 10L
        val messaging =
            object : PeerBlocks {
                override suspend fun block(peer: TransportPeerId): Boolean {
                    if (peer == alex.toTransport() && now == 0L) return false
                    daos.blocks.block(peer.toBytes(), now++)
                    return true
                }

                override suspend fun unblock(peer: TransportPeerId): Boolean {
                    daos.blocks.unblock(peer.toBytes())
                    return true
                }
            }
        val repository = DefaultBlockRepository(daos.blocks, messaging, dispatchers)
        daos.chats.ensurePrivateChat(alex.value.toBytes(), nowMs = 7)

        repository.blocked.test {
            assertEquals(emptyList(), awaitItem())
            assertTrue(repository.block(alex))
            assertEquals(listOf(alex), awaitItem().map { it.peer.id })
            assertTrue(repository.block(stranger))
            val both = awaitItem()
            assertEquals(
                listOf(stranger to 11L, alex to 10L),
                both.map { it.peer.id to it.since.toEpochMilliseconds() },
            )
            assertTrue(both.all { it.peer.blocked })
            assertEquals(Instant.fromEpochMilliseconds(7), both.last().peer.lastSeen)

            daos.peers.setAnnounced(AnnouncedPeer(alex.value.toBytes().copyOf(32), "Alex", null, sequence = 1))
            assertEquals(listOf(null, "Alex"), awaitItem().map { it.peer.nickname })

            assertTrue(repository.unblock(stranger))
            assertEquals(listOf(alex), awaitItem().map { it.peer.id })
            expectNoEvents()
        }
        assertTrue(repository.unblock(alex))
        now = 0
        assertFalse(repository.block(alex), "messaging could not store it")
        assertEquals(emptyList(), repository.blocked.first())
    }
}
