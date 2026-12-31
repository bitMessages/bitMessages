package com.yet1other.bit.data.peer

import app.cash.turbine.test
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.ProvenPeer
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.peer.AnnouncedPeer
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Person
import com.yet1other.bit.messaging.Messaging
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.messaging.model.VoiceNote
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

/** Over a real database, on the JVM and on iOS. */
class DefaultPeopleRepositoryTest {
    private val messaging =
        object : Messaging {
            override val nearby = MutableStateFlow(emptySet<PeerId>())
            override val typing = MutableStateFlow(emptySet<PeerId>())

            override suspend fun sendText(chatId: Long, text: String, replyTo: MessageId?) = error("sendText")

            override suspend fun sendVoice(chatId: Long, note: VoiceNote, replyTo: MessageId?) = error("sendVoice")

            override suspend fun setReactions(target: MessageId, emoji: List<String>) = error("setReactions")

            override suspend fun deleteMessages(ids: List<MessageId>, forEveryone: Boolean) = error("deleteMessages")

            override suspend fun markReadUpTo(chatId: Long, upTo: MessageId) = error("markReadUpTo")

            override suspend fun setTyping(chatId: Long, typing: Boolean) = error("setTyping")

            override suspend fun chatWith(peer: PeerId) = error("chatWith")
        }

    private fun key(n: Int) = ByteArray(32) { n.toByte() }

    private fun id(n: Int) = PeerId.of(key(n).copyOf(8))

    private suspend fun DatabaseDaos.session(n: Int, at: Long) =
        ChatId(
            checkNotNull(
                chats.recordPeer(ProvenPeer(key(n).copyOf(8), key(n), ByteArray(32), ByteArray(32)), nowMs = at),
            ),
        )

    private fun people(block: suspend TestScope.(DatabaseDaos, DefaultPeopleRepository) -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher)
        val daos =
            DatabaseDaos.create(
                AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver),
                dispatchers,
            )
        block(daos, DefaultPeopleRepository(daos.peers, messaging, dispatchers))
    }

    @Test
    fun everybodyWithASessionIsThereOnceWithTheirChat() = people { daos, repository ->
        val alex = daos.session(1, at = 5)
        val maria = daos.session(2, at = 6)
        daos.session(1, at = 9)
        daos.peers.setAnnounced(AnnouncedPeer(key(1), "Alex", null, sequence = 1))
        messaging.nearby.value = setOf(id(2))

        val people = repository.people.first().sortedBy { it.chat.value }

        assertEquals(listOf(alex to false, maria to true), people.map { it.chat to it.nearby })
        assertEquals(listOf(id(1).toDomain(), id(2).toDomain()), people.map { it.peer.id })
        assertEquals(listOf("Alex", null), people.map { it.peer.nickname })
        assertEquals(Instant.fromEpochMilliseconds(9), people.first().peer.lastSeen)
    }

    @Test
    fun savedLiveAndAChatOnlyOpenedAreNotPeople() = people { daos, repository ->
        daos.live.ensureChat(1)
        daos.saved.ensureChat(1)
        val opened = ChatId(daos.chats.openPrivateChat(key(3).copyOf(8), nowMs = 1))
        assertEquals(emptyList(), repository.people.first())

        assertEquals(opened, daos.session(3, at = 2))
        assertEquals(listOf(opened), repository.people.first().map(Person::chat))
    }

    @Test
    fun aChangeIsShownAndAWriteThatChangesNothingIsNot() = people { daos, repository ->
        val chat = daos.session(1, at = 5)
        repository.people.test {
            assertEquals(false, awaitItem().single().peer.known)
            messaging.nearby.value = setOf(id(1))
            assertEquals(true, awaitItem().single().nearby)

            daos.chats.setMuted(listOf(chat.value), true) // writes to the chat, and no person changes
            messaging.nearby.value = setOf(id(1), id(9))
            testScheduler.advanceUntilIdle()
            expectNoEvents()

            daos.messages.insertOutgoing(
                NewOutgoing(ByteArray(16), chat.value, key(1).copyOf(8), "hi", 10, 999, MessageStatus.QUEUED),
            )
            assertEquals(true, awaitItem().single().peer.known, "the user wrote to them")

            daos.blocks.block(key(1).copyOf(8), nowMs = 11)
            assertEquals(true, awaitItem().single().peer.blocked)
        }
    }
}
