package com.yet1other.bit.notifications

import com.yet1other.bit.domain.chat.ChatHistory
import com.yet1other.bit.domain.chat.ChatHistoryRepository
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.HistoryPlace
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.domain.wipe.WipeStep
import com.yet1other.bit.feature.chat.UnsentTexts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

private val SAM = ChatId(1)
private val KEY = MessageKey("shown")

/**
 * What each action did, in order: "send", "read", "draft", and what the notification heard; "done" comes last, once.
 */
class MessageActionsTest {
    private val log = mutableListOf<String>()
    private val wipe = MutableStateFlow<WipeState>(WipeState.Idle)
    private var peer: Peer? = peer(blocked = false)
    private var group: GroupSummary? = null
    private var result: SendResult = SendResult.Committed

    /** The phone stores no message, no read mark, no draft. */
    private var sendFull = false
    private var readFull = false
    private var draftFull = false
    private var sending = CompletableDeferred(Unit)
    private var drawing = CompletableDeferred(Unit)

    private fun peer(blocked: Boolean) =
        Peer(
            id = PeerId(0x3F2A_0000_0000_0001),
            nickname = "Sam",
            avatar = Avatar.Shape(index = 0, color = 0),
            verified = false,
            favorite = false,
            blocked = blocked,
            lastSeen = null,
            known = true,
        )

    /** The gate of the database refuses everything. */
    private var sealed = false
    private var sealedAfterSend = false

    private val chats =
        object : ChatRepository {
            override fun chats(): Flow<List<ChatSummary>> = error("unused")

            override fun chat(id: ChatId) =
                flowOf(
                    group?.let { ChatHeader(id, ChatKind.Group, nearby = false, group = it) }
                        ?: peer
                            ?.takeIf { id == SAM }
                            ?.let { ChatHeader(id, ChatKind.Private("3F2A"), nearby = false, peer = it) },
                )

            override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails = error("unused")

            override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?): SendResult {
                sending.await()
                if (sealed) throw CancellationException("sealed")
                if (sendFull) throw NotStoredException(IllegalStateException())
                log += "send $text quoting ${replyTo?.value}"
                return result
            }

            override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>): SetReactionsResult =
                error("unused")

            override suspend fun deleteMessages(
                chat: ChatId,
                keys: List<MessageKey>,
                forEveryone: Boolean,
            ): DeleteMessagesResult = error("unused")

            override suspend fun setTyping(chat: ChatId, typing: Boolean) = error("unused")

            override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) = error("unused")

            override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) = error("unused")

            override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) = error("unused")
        }
    private val history =
        object : ChatHistoryRepository {
            override fun history(chat: ChatId, start: HistoryPlace): ChatHistory = error("unused")

            override fun message(chat: ChatId, key: MessageKey): Flow<ChatMessage?> = error("unused")

            override suspend fun messages(chat: ChatId, keys: Set<MessageKey>): List<ChatMessage> = error("unused")

            override fun search(chat: ChatId, query: String): Flow<List<MessageKey>> = error("unused")

            override suspend fun clear(chat: ChatId): DeleteMessagesResult = error("unused")

            override suspend fun markRead(chat: ChatId, upTo: MessageKey) {
                if (sealedAfterSend) throw CancellationException("sealed")
                if (readFull) throw NotStoredException(IllegalStateException())
                log += "read ${upTo.value}"
            }
        }
    private val unsent = UnsentTexts { _, text ->
        if (!draftFull) log += "draft $text"
        !draftFull
    }
    private val notifications =
        object : AnsweredNotifications {
            override fun sent(chat: ChatId) {
                log += "sent"
            }

            override suspend fun notSent(chat: ChatId, kept: Boolean) {
                drawing.await()
                log += "not sent, kept $kept"
            }

            override suspend fun drawAgain(chat: ChatId) {
                drawing.await()
                log += "again"
            }

            override fun end() = Unit
        }

    private fun TestScope.actions() =
        MessageActions(
            chats,
            history,
            unsent,
            wipe,
            notifications,
            CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job()),
        )

    private fun TestScope.reply(text: String = "hi", chat: ChatId = SAM): List<String> {
        log.clear()
        actions().reply(chat, KEY, text, lost = { log += "lost" }) { log += "done" }
        return log.toList()
    }

    private fun TestScope.markRead(chat: ChatId = SAM): List<String> {
        log.clear()
        actions().markRead(chat, KEY) { log += "done" }
        return log.toList()
    }

    @Test
    fun aReplyIsAnOrdinaryTextAndReadsUpToTheMessageItAnswers() = runTest {
        assertEquals(listOf("send hi quoting null", "sent", "read shown", "done"), reply())
    }

    @Test
    fun markAsReadReadsUpToTheMessageShown() = runTest {
        assertEquals(listOf("read shown", "done"), markRead())
    }

    /** The system may stop the app when it has its answer. */
    @Test
    fun theSystemGetsItsAnswerOnlyWhenTheReplyIsStored() = runTest {
        sending = CompletableDeferred()
        assertEquals(emptyList(), reply())

        sending.complete(Unit)

        assertEquals("done", log.last())
    }

    /** iOS may suspend the app right after its answer, and the user would never see that the reply was not sent. */
    @Test
    fun theSystemGetsItsAnswerOnlyWhenTheNotificationIsDrawn() = runTest {
        result = SendResult.Invalid
        drawing = CompletableDeferred()
        assertEquals(listOf("send long quoting null", "draft long"), reply("long"))

        drawing.complete(Unit)

        assertEquals(listOf("not sent, kept true", "done"), log.takeLast(2))
    }

    @Test
    fun aReplyThatIsTooLongOrDoesNotFitOnThePhoneGoesWholeToTheComposerAndReadsNothing() = runTest {
        result = SendResult.Invalid
        assertEquals(listOf("send long quoting null", "draft long", "not sent, kept true", "done"), reply("long"))

        sendFull = true
        assertEquals(listOf("draft hi", "not sent, kept true", "done"), reply())

        draftFull = true
        assertEquals(listOf("not sent, kept false", "done"), reply())
    }

    @Test
    fun anEmptyReplyLeavesTheComposerAlone() = runTest {
        result = SendResult.Invalid

        assertEquals(listOf("send   quoting null", "not sent, kept false", "done"), reply(" "))
    }

    @Test
    fun aReadMarkThatWasNotStoredLeavesTheNotification() = runTest {
        readFull = true

        assertEquals(listOf("again", "done"), markRead())
        assertEquals(listOf("send hi quoting null", "sent", "again", "done"), reply())
    }

    @Test
    fun nothingHappensDuringAWipeItsHoldAndItsCountdown() = runTest {
        for (state in
            listOf(
                WipeState.Holding(0.5f),
                WipeState.CountingDown(3),
                WipeState.Erasing(WipeStep.Keys),
                WipeState.Failed(WipeStep.Keys),
            )) {
            wipe.value = state
            assertEquals(listOf("again", "done"), reply(), "$state")
            assertEquals(listOf("again", "done"), markRead(), "$state")
        }
    }

    @Test
    fun nothingHappensForAChatThatIsGoneOrWhosePeerIsBlocked() = runTest {
        assertEquals(listOf("again", "done"), reply(chat = ChatId(2)))
        assertEquals(listOf("again", "done"), markRead(chat = ChatId(2)))

        peer = peer(blocked = true)
        assertEquals(listOf("again", "done"), reply())
        assertEquals(listOf("again", "done"), markRead())
    }

    @Test
    fun aGroupIsAnsweredWhileYouAreInIt() = runTest {
        group =
            GroupSummary(
                "Camp B",
                members = 3,
                invited = 0,
                reachable = 0,
                membership = GroupMembership.Member,
                avatar = Avatar.Letter(3),
            )
        assertEquals(listOf("send hi quoting null", "sent", "read shown", "done"), reply())
        group = group?.copy(membership = GroupMembership.Removed)
        assertEquals(listOf("again", "done"), reply())
        group = group?.copy(membership = GroupMembership.Invited)
        assertEquals(listOf("again", "done"), markRead())
    }

    @Test
    fun aPhoneThatStaysLockedSaysThatTheReplyWasNotSentAndStoresNothing() = runTest {
        actions().refuseLocked(SAM, reply = true) { log += "done" }
        actions().refuseLocked(SAM, reply = false) { log += "done" }

        assertEquals(listOf("not sent, kept false", "done", "again", "done"), log)
    }

    /** The app closes over a damaged database, and its own notifications go with it. */
    @Test
    fun aReplyThatMeetsAClosedDatabaseIsSaidToBeLost() = runTest {
        sealed = true
        assertEquals(listOf("lost", "done"), reply())

        // On its way when the database closes.
        sealed = false
        sending = CompletableDeferred()
        actions().reply(SAM, KEY, "hi", lost = { log += "lost" }) { log += "done" }
        log.clear()
        sealed = true
        sending.complete(Unit)
        assertEquals(listOf("lost", "done"), log)
    }

    @Test
    fun aReplyThatIsStoredBeforeTheDatabaseClosesIsNotSaidToBeLost() = runTest {
        sealedAfterSend = true
        assertEquals(listOf("send hi quoting null", "sent", "done"), reply())
        assertEquals(listOf("done"), markRead())
    }

    /** The wipe seals the database too, and nothing of the app may appear then. */
    @Test
    fun aReplyThatTheWipeCutsOffSaysNothing() = runTest {
        sending = CompletableDeferred()
        actions().reply(SAM, KEY, "hi", lost = { log += "lost" }) { log += "done" }
        sealed = true
        wipe.value = WipeState.Erasing(WipeStep.Keys)
        sending.complete(Unit)
        assertEquals(listOf("done"), log)
    }

    @Test
    fun aChatDeletedWhileTheReplyWasWrittenGetsNoDraft() = runTest {
        result = SendResult.NoSuchChat

        assertEquals(listOf("send hi quoting null", "again", "done"), reply())
    }
}
