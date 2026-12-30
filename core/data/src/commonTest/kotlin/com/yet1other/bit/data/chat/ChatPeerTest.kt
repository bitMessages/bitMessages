package com.yet1other.bit.data.chat

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.data.NoFiles
import com.yet1other.bit.data.live.DefaultLiveAreaRepository
import com.yet1other.bit.data.live.LiveEvent
import com.yet1other.bit.data.live.LiveOutgoing
import com.yet1other.bit.data.live.LiveRetention
import com.yet1other.bit.data.live.LiveSource
import com.yet1other.bit.data.live.NoGroups
import com.yet1other.bit.data.live.NoMessaging
import com.yet1other.bit.data.live.NoVault
import com.yet1other.bit.data.peer.DefaultPeerRepository
import com.yet1other.bit.data.peer.PeerRetention
import com.yet1other.bit.data.peer.toTransport
import com.yet1other.bit.data.saved.DefaultSavedMessagesRepository
import com.yet1other.bit.data.settings.FakeSettingsRepository
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.peer.AnnounceWrite
import com.yet1other.bit.database.peer.AnnouncedPeer
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** The peer in a chat's row and header (ADR-055), over a real database, on the JVM and on iOS. */
class ChatPeerTest {
    private val alex = PeerId(0x3F2A_9C1E_77B0_D45A)
    private val maria = PeerId(0x0102_0304_0506_0708)

    private class Fixture(
        val test: TestScope,
        val daos: DatabaseDaos,
        val chats: DefaultChatRepository,
        val messaging: NoMessaging,
        dispatchers: AppDispatchers,
    ) {
        val peers = DefaultPeerRepository(daos.peers, daos.blocks, dispatchers)

        suspend fun chat(peer: PeerId, at: Long) = ChatId(daos.chats.ensurePrivateChat(peer.bytes(), at))

        suspend fun announce(peer: PeerId, name: String, seed: Int?, sequence: Long) =
            assertEquals(
                AnnounceWrite.Written,
                daos.peers.setAnnounced(AnnouncedPeer(peer.bytes().copyOf(32), name, seed, sequence)),
            )

        fun <T> seen(flow: Flow<T>): List<T> =
            mutableListOf<T>().also { into ->
                test.backgroundScope.launch { flow.collect { into += it } }
                test.runCurrent()
            }
    }

    private fun chats(block: suspend Fixture.() -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher)
        val daos =
            DatabaseDaos.create(
                AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver),
                dispatchers,
            )
        val messaging = NoMessaging()
        val wall = WallClock { 1_000 }
        var next = 0
        val random = RandomBytes { size -> ByteArray(size) { (++next).toByte() } }
        val saved = DefaultSavedMessagesRepository(daos.saved, daos.settings, wall, random, NoFiles)
        val live =
            DefaultLiveAreaRepository(
                daos.live,
                QuietLive,
                LiveRetention(daos.live, daos.settings),
                PeerRetention(daos.peers, messaging, daos.settings),
                wall,
                random,
                dispatchers,
            )
        val repository =
            DefaultChatRepository(
                daos.chats,
                daos.messages,
                messaging,
                FakeSettingsRepository(),
                saved,
                live,
                NoGroups,
                NoVault,
                dispatchers,
                wall,
            )
        Fixture(this, daos, repository, messaging, dispatchers).block()
    }

    @Test
    fun theRowAndTheHeaderSayThatThePeerIsBlocked() = chats {
        val chat = chat(alex, at = 7)
        chat(maria, at = 6)
        val rows = seen(chats.chats())
        val headers = seen(chats.chat(chat))
        suspend fun check(expected: Boolean) {
            test.runCurrent()
            assertEquals(
                mapOf(alex to expected, maria to false),
                rows.last().mapNotNull { it.peer }.associate { it.id to it.blocked },
            )
            assertEquals(expected, headers.last()?.peer?.blocked)
        }
        check(false)
        daos.blocks.block(alex.bytes(), nowMs = 8)
        check(true)
        daos.blocks.unblock(alex.bytes())
        check(false)
    }

    @Test
    fun theRowAndTheHeaderNameThePeerBeforeAndAfterEveryAnnounce() = chats {
        val chat = chat(alex, at = 7)
        val rows = seen(chats.chats())
        val headers = seen(chats.chat(chat))

        val before = assertNotNull(rows.last().single().peer)
        assertEquals(PeerName(null, "3F2A"), before.name, "the code alone")
        assertEquals(Avatar.Shape(0x22, 0x0F), before.avatar, "the default of the key")
        assertEquals(Instant.fromEpochMilliseconds(7), before.lastSeen)
        assertEquals(before, headers.last()?.peer)
        assertEquals(before, peers.peer(alex).first(), "as the peer's own flow has it")

        announce(alex, "Alex #0102", seed = 0x100501, sequence = 1)
        test.runCurrent()
        val announced = before.copy(nickname = "Alex", avatar = Avatar.Emoji(5, 1))
        assertEquals(announced, rows.last().single().peer)
        assertEquals(announced, headers.last()?.peer)

        announce(alex, "Sasha", seed = 0x100501, sequence = 2)
        test.runCurrent()
        assertEquals("Sasha" to "Sasha", rows.last().single().peer?.nickname to headers.last()?.peer?.nickname)

        announce(alex, "Sasha", seed = 0x000C03, sequence = 3)
        test.runCurrent()
        assertEquals(Avatar.Shape(0x0C, 3), rows.last().single().peer?.avatar)
        assertEquals(Avatar.Shape(0x0C, 3), headers.last()?.peer?.avatar)
        assertEquals("3F2A", rows.last().single().peerCode)
        assertEquals(4 to 4, rows.size to headers.size, "one emission for each change")
    }

    @Test
    fun aPeerIsKnownInTheRowAndTheHeaderOnceTheUserWrote() = chats {
        val chat = chat(alex, at = 7)
        assertEquals(
            false to false,
            chats.chats().first().single().peer?.known to chats.chat(chat).first()?.peer?.known,
        )

        daos.messages.insertOutgoing(
            NewOutgoing(ByteArray(16) { 1 }, chat.value, alex.bytes(), "hi", 10, 999, MessageStatus.QUEUED),
        )

        assertEquals(true to true, chats.chats().first().single().peer?.known to chats.chat(chat).first()?.peer?.known)
    }

    @Test
    fun anAnnounceChangesItsOwnRowOnlyAndMovesNoChat() = chats {
        val old = chat(alex, at = 5)
        val new = chat(maria, at = 9)
        assertEquals(
            true,
            daos.messages.insertIncoming(NewIncoming(ByteArray(16) { 1 }, old.value, alex.bytes(), 1, 6, 6, "hi", 0)) {
                6
            },
        )
        val rows = seen(chats.chats())
        val headerOfMaria = seen(chats.chat(new))
        val before = rows.last()
        assertEquals(listOf(new to 0, old to 1), before.map { it.id to it.unread })

        announce(alex, "Alex", seed = null, sequence = 1)
        test.runCurrent()

        assertEquals(
            before.map { if (it.id == old) it.copy(peer = it.peer?.copy(nickname = "Alex")) else it },
            rows.last(),
        )
        assertEquals(2, rows.size)
        assertEquals(1, headerOfMaria.size, "the other chat's header says nothing new")
    }

    @Test
    fun savedAndLiveHaveNoPeer() = chats {
        val saved = ChatId(daos.saved.ensureChat(1))
        val live = ChatId(daos.live.ensureChat(1))

        val headers: List<ChatHeader?> = listOf(chats.chat(saved).first(), chats.chat(live).first())

        assertEquals(listOf(ChatKind.Saved, ChatKind.Live), headers.map { it?.kind })
        assertNull(headers[0]?.peer)
        assertNull(headers[1]?.peer)
    }

    /**
     * The rows are read again after every write to a peer, a chat or a message, and most of them change nothing here.
     */
    @Test
    fun whatChangesNothingShownIsNotEmitted() = chats {
        val chat = chat(alex, at = 7)
        announce(alex, "Alex", seed = 0x000C03, sequence = 1)
        val rows = seen(chats.chats())
        val headers = seen(chats.chat(chat))

        daos.chats.ensurePrivateChat(alex.bytes(), 6) // seen earlier: last_seen stays
        test.runCurrent()
        announce(alex, "Alex #3F2A", seed = 0x000C03, sequence = 2) // shown as before
        test.runCurrent()
        daos.chats.openPrivateChat(maria.bytes(), 8) // somebody without a row on Chats
        test.runCurrent()
        announce(maria, "Maria", seed = null, sequence = 1)
        test.runCurrent()
        messaging.nearby.value = setOf(maria.toTransport())
        test.runCurrent()

        assertEquals(1 to 1, rows.size to headers.size)
    }

    /** Each announce that is stored is one write. A repeated one is never stored (PeerWriter). */
    @Test
    fun twentyAnnouncesEmitTheListAtMostTwentyTimesAndTheSameAgainNever() = chats {
        val near = List(20) { PeerId((it + 1L) shl 48) }
        near.forEach { chat(it, at = 7) }
        val rows = seen(chats.chats())

        near.forEach {
            announce(it, "Alex", seed = null, sequence = 1)
            test.runCurrent()
        }
        assertEquals(1 + 20, rows.size)
        assertEquals(List(20) { "Alex" }, rows.last().map { it.peer?.nickname })

        near.forEach {
            announce(it, "Alex", seed = null, sequence = 2)
            test.runCurrent()
        }
        assertEquals(1 + 20, rows.size, "a newer announce that says the same")
    }

    /** More chats than the 999 values that SQLite takes on Android 10 and 11. */
    @Test
    fun aThousandChatsHaveTheirPeers() = chats {
        val ids = List(1_000) { PeerId((it + 1L) shl 48) }
        ids.forEachIndexed { i, id ->
            chat(id, at = i + 1L)
            if (i % 2 == 0) announce(id, "Peer $i", seed = null, sequence = 1)
        }

        val rows: List<ChatSummary> = chats.chats().first()

        assertEquals(ids.reversed(), rows.map { it.peer?.id }, "newest first, as before")
        assertEquals(
            List(1_000) { i -> if (i % 2 == 0) "Peer $i" else null }.reversed(),
            rows.map { it.peer?.nickname },
        )
        assertEquals(rows.map { it.peerCode }, rows.map { it.peer?.name?.code })
    }
}

private fun PeerId.bytes(): ByteArray = value.toBytes()

private object QuietLive : LiveSource {
    override val events: Flow<LiveEvent> = emptyFlow()
    override val area = flowOf(LiveArea(0, bluetoothOn = null))

    override suspend fun broadcast(message: LiveOutgoing) = false
}
