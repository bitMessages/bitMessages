package com.yet1other.bit.feature.chat.sheet.info.store

import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.group.model.GroupReceipt
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.chat.DayLabel
import com.yet1other.bit.feature.chat.MessageStatus
import com.yet1other.bit.feature.chat.Moment
import com.yet1other.bit.feature.chat.TestHistory
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.sheet.info.MessageInfoComponent
import com.yet1other.bit.feature.chat.sheet.info.mapper.toModel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class MessageInfoStoreTest {

    private val at = Instant.parse("2026-11-27T14:03:00Z")
    private val messages =
        MutableStateFlow(
            listOf(
                ChatMessage(MessageKey("a"), "hi", mine = false, status = null, at = at),
                ChatMessage(MessageKey("b"), "On my way", mine = true, status = DeliveryStatus.Sent, at = at),
            ),
        )
    /** What the message table keeps, by key; read again when the message changes. */
    private val details = mutableMapOf<String, MessageDetails>()
    private val repository =
        object : ChatRepository {
            override fun chats(): Flow<List<ChatSummary>> = emptyFlow()

            override fun chat(id: ChatId): Flow<ChatHeader?> = emptyFlow()

            override suspend fun sendText(
                chat: ChatId,
                text: String,
                replyTo: com.yet1other.bit.domain.chat.model.MessageKey?,
            ): SendResult = SendResult.Committed

            override suspend fun setReactions(
                chat: ChatId,
                key: com.yet1other.bit.domain.chat.model.MessageKey,
                emoji: List<String>,
            ) = SetReactionsResult.Committed

            override suspend fun setTyping(chat: com.yet1other.bit.domain.chat.model.ChatId, typing: Boolean) = Unit

            override suspend fun setPinned(chats: Set<com.yet1other.bit.domain.chat.model.ChatId>, on: Boolean) = Unit

            override suspend fun setArchived(chats: Set<com.yet1other.bit.domain.chat.model.ChatId>, on: Boolean) = Unit

            override suspend fun setMuted(chats: Set<com.yet1other.bit.domain.chat.model.ChatId>, on: Boolean) = Unit

            override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = details[key.value]

            override suspend fun deleteMessages(
                chat: ChatId,
                keys: List<com.yet1other.bit.domain.chat.model.MessageKey>,
                forEveryone: Boolean,
            ) = DeleteMessagesResult.Committed(0)
        }
    private val stores = mutableListOf<MessageInfoStore>()

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        stores.forEach { it.dispose() }
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    private fun store(key: String): MessageInfoStore =
        MessageInfoStoreFactory(DefaultStoreFactory(), repository, TestHistory { messages })
            .create(ChatId(1), MessageKey(key))
            .also { stores += it }

    @Test
    fun itShowsTheMessageItsStatusAndTime() {
        val model = store("b").state.toModel(TimeZone.UTC, NOW)

        assertEquals(ChatComponent.Body.Text("On my way"), model.body)
        assertTrue(model.mine)
        assertEquals(MessageStatus.Sent, model.status)
        assertEquals(Moment(DayLabel.Today, "14:03"), model.at)
        assertEquals(emptyList(), model.steps, "no stored times yet")
        assertNull(model.transport)
        assertNull(model.path)
    }

    @Test
    fun itFollowsTheStatus() {
        val store = store("b")

        messages.value = messages.value.map { if (it.mine) it.copy(status = DeliveryStatus.Delivered) else it }

        assertEquals(MessageStatus.Delivered, store.state.toModel(TimeZone.UTC, NOW).status)
    }

    @Test
    fun thePeersMessageHasNoStatus() {
        val model = store("a").state.toModel(TimeZone.UTC, NOW)

        assertNull(model.status)
        assertEquals(false, model.mine)
    }

    @Test
    fun yourTextInAGroupSaysWhoHasIt() {
        fun peer(id: Long, nickname: String) =
            Peer(
                PeerId(id),
                nickname,
                Avatar.Shape(0, 0),
                verified = false,
                favorite = false,
                blocked = false,
                lastSeen = null,
                known = true,
            )
        val receipts =
            listOf(
                GroupReceipt(peer(0x371C_0000_0000_0001, "Alex"), false),
                GroupReceipt(peer(0x7C41_0000_0000_0002, "Sam"), true),
            )
        details["b"] = MessageDetails(sentAt = at, receipts = receipts)
        details["a"] = MessageDetails(sentAt = at, receipts = receipts)

        assertEquals(
            listOf("Alex" to false, "Sam" to true),
            store("b").state.toModel(TimeZone.UTC, NOW).receipts.map { it.name.nickname to it.delivered },
        )
        assertEquals(emptyList(), store("a").state.toModel(TimeZone.UTC, NOW).receipts)
    }

    @Test
    fun aMissingMessageHasNoBody() {
        val model = store("zz").state.toModel(TimeZone.UTC, NOW)

        assertNull(model.body)
        assertNull(model.at)
    }

    @Test
    fun anEditShowsItsTimeAndThatThePeerHasTheOldTextYet() {
        val edited = Instant.parse("2026-11-27T14:20:00Z")
        details["b"] = MessageDetails(sentAt = at, editedAt = edited, editWaiting = true)
        details["a"] = MessageDetails(sentAt = at, editedAt = edited)

        val own = store("b").state.toModel(TimeZone.UTC, NOW)
        assertEquals(Moment(DayLabel.Today, "14:20"), own.editedAt)
        assertTrue(own.editWaiting)

        val peers = store("a").state.toModel(TimeZone.UTC, NOW)
        assertEquals(Moment(DayLabel.Today, "14:20"), peers.editedAt)
        assertEquals(false, peers.editWaiting)
    }

    @Test
    fun anOwnMessageShowsItsStepsWithTheirStoredTimes() {
        details["b"] =
            MessageDetails(
                sentAt = Instant.parse("2026-11-27T14:03:00Z"),
                deliveredAt = Instant.parse("2026-11-27T14:05:00Z"),
                readAt = Instant.parse("2026-11-27T14:09:00Z"),
            )
        val store = store("b")

        assertEquals(
            listOf(MessageInfoComponent.Step(MessageInfoComponent.StepKind.Sent, Moment(DayLabel.Today, "14:03"))),
            store.state.toModel(TimeZone.UTC, NOW).steps,
            "Sent: no delivery or read step yet",
        )

        messages.value = messages.value.map { if (it.mine) it.copy(status = DeliveryStatus.Read) else it }

        val model = store.state.toModel(TimeZone.UTC, NOW)
        assertEquals(
            listOf("14:03", "14:05", "14:09"),
            model.steps.map { it.at.time },
        )
        assertEquals(MessageInfoComponent.StepKind.entries, model.steps.map { it.kind })
        assertNull(model.path, "own messages keep no hop count")
    }

    @Test
    fun aReadTimeIsShownOnlyOnceTheMessageIsRead() {
        details["b"] =
            MessageDetails(
                sentAt = Instant.parse("2026-11-27T14:03:00Z"),
                deliveredAt = Instant.parse("2026-11-27T14:05:00Z"),
                readAt = Instant.parse("2026-11-27T14:04:00Z"),
            )
        messages.value = messages.value.map { if (it.mine) it.copy(status = DeliveryStatus.Delivered) else it }

        assertEquals(
            listOf(MessageInfoComponent.StepKind.Sent, MessageInfoComponent.StepKind.Delivered),
            store("b").state.toModel(TimeZone.UTC, NOW).steps.map { it.kind },
            "a voice note's read mark is kept while its parts arrive; Delivered shows no read time",
        )
    }

    @Test
    fun aQueuedMessageHasNoStepsButItsStatus() {
        messages.value = messages.value.map { if (it.mine) it.copy(status = DeliveryStatus.Queued) else it }
        details["b"] = MessageDetails(sentAt = at)

        val model = store("b").state.toModel(TimeZone.UTC, NOW)

        assertEquals(emptyList(), model.steps)
        assertEquals(MessageStatus.Queued, model.status)
    }

    @Test
    fun thePeersMessageShowsWhenItArrivedAndItsPath() {
        details["a"] = MessageDetails(sentAt = at, receivedAt = Instant.parse("2026-11-27T14:30:00Z"), hops = 2)

        val model = store("a").state.toModel(TimeZone.UTC, NOW)

        assertEquals(Moment(DayLabel.Today, "14:30"), model.at)
        assertEquals(MessageInfoComponent.Path.ViaHops(2), model.path)
        assertEquals(emptyList(), model.steps)
    }

    @Test
    fun noHopsMeansDirectAndAnUnknownCountShowsNoPath() {
        details["a"] = MessageDetails(sentAt = at, receivedAt = at, hops = 0)
        assertEquals(MessageInfoComponent.Path.Direct, store("a").state.toModel(TimeZone.UTC, NOW).path)

        details["a"] = MessageDetails(sentAt = at, receivedAt = at, hops = null)
        assertNull(store("a").state.toModel(TimeZone.UTC, NOW).path)
    }

    private companion object {
        val NOW: Instant = Instant.parse("2026-11-27T15:00:00Z")
    }
}
