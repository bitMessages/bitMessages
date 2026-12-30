package com.yet1other.bit.feature.groups

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.group.model.Group
import com.yet1other.bit.domain.group.model.GroupMember
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.block.PreviewBlockPeerComponent
import com.yet1other.bit.feature.groups.invitation.DefaultInvitationComponentFactory
import com.yet1other.bit.feature.groups.invitation.InvitationComponent
import com.yet1other.bit.feature.groups.invitation.InvitationComponent.Output
import com.yet1other.bit.feature.groups.invitation.store.InvitationStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class InvitationComponentTest {

    private val groups = FakeGroupRepository()
    private val lifecycle = LifecycleRegistry()
    private val outputs = mutableListOf<Output>()
    private val asked = mutableListOf<String?>()
    private var blockOutput: ((BlockPeerComponent.Output) -> Unit)? = null
    private val opened = mutableListOf<ChatId>()
    private val header = MutableStateFlow<ChatHeader?>(ChatHeader(ChatId(5), ChatKind.Group, nearby = false))
    private val chats =
        object : ChatRepository {
            override suspend fun markOpened(chat: ChatId) {
                opened += chat
            }

            override fun chats(): Flow<List<ChatSummary>> = error("not here")

            override fun chat(id: ChatId): Flow<ChatHeader?> = header

            override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?): SendResult =
                error("not here")

            override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>): SetReactionsResult =
                error("not here")

            override suspend fun deleteMessages(
                chat: ChatId,
                keys: List<MessageKey>,
                forEveryone: Boolean,
            ): DeleteMessagesResult = error("not here")

            override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit

            override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = null
        }
    private val sam = peer(0x7C41, "Sam")

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        lifecycle.resume()
        groups.group.value = group(GroupMembership.Invited)
    }

    @AfterTest
    fun tearDown() {
        lifecycle.destroy()
        Dispatchers.resetMain()
    }

    private fun group(membership: GroupMembership) =
        Group(
            GroupSummary(
                "Camp B",
                members = 5,
                invited = 2,
                reachable = 1,
                membership = membership,
                avatar = Avatar.Letter(3),
            ),
            yours = false,
            members = listOf(GroupMember(sam, you = false, creator = true, joined = true, reachable = true)),
            defaultAvatar = Avatar.Letter(3),
        )

    private fun invitation(): InvitationComponent =
        DefaultInvitationComponentFactory(
            InvitationStoreFactory(DefaultStoreFactory(), groups, chats),
            block = { _, peer, nickname, onOutput ->
                asked += nickname
                blockOutput = onOutput
                PreviewBlockPeerComponent(PeerName(nickname, peer.code), onOutput)
            },
        )(DefaultComponentContext(lifecycle), ChatId(5)) {
            outputs += it
        }

    @Test
    fun itSaysWhoAsksAndHowManyAreInIt() {
        val model = invitation().model.value
        assertEquals("Camp B" to 3, model.name to model.members, "who has not answered is not in it")
        assertEquals(sam.name, model.inviter?.name)
        assertEquals(emptyList(), groups.calls)
        assertEquals(listOf(ChatId(5)), opened, "seen, so no longer unread")
    }

    @Test
    fun joinOpensTheChatOnceItIsStoredAndTwoTapsAreOneAnswer() {
        val gate = CompletableDeferred<Unit>()
        groups.gate = gate
        val invitation = invitation()
        invitation.onJoinClicked()
        invitation.onDeclineClicked()
        invitation.onBlockClicked()
        assertTrue(invitation.model.value.answering)
        assertEquals(emptyList(), outputs)

        groups.group.value = group(GroupMembership.Member)
        gate.complete(Unit)
        assertEquals(listOf("join"), groups.calls)
        assertEquals(listOf<Output>(Output.Joined), outputs)
        assertEquals(emptyList(), asked)
    }

    /** The chat is gone with a Decline, or it is the old one again: neither is "taken back". */
    @Test
    fun declineClosesItAndDoesNotSayThatItWasTakenBack() {
        val gate = CompletableDeferred<Unit>()
        groups.gate = gate
        val invitation = invitation()
        invitation.onDeclineClicked()
        takenBack()
        assertFalse(invitation.model.value.gone)
        gate.complete(Unit)
        assertEquals(listOf("decline"), groups.calls)
        assertEquals(listOf<Output>(Output.Closed), outputs)
    }

    @Test
    fun closedItIsNotAnswered() {
        invitation().onCloseClicked()
        assertEquals(listOf<Output>(Output.Closed), outputs)
        assertEquals(emptyList(), groups.calls)
    }

    @Test
    fun closedDuringAnAnswerItStillTellsWhatCameOfIt() {
        fun closed(result: () -> Unit): List<Output> {
            outputs.clear()
            val gate = CompletableDeferred<Unit>().also { groups.gate = it }
            val invitation = invitation()
            result()
            invitation.onJoinClicked()
            invitation.onCloseClicked()
            assertEquals(emptyList(), outputs)
            gate.complete(Unit)
            return outputs.toList()
        }
        assertEquals(listOf<Output>(Output.Joined), closed {})
        assertEquals(listOf<Output>(Output.Closed), closed { groups.joins = false })
        assertEquals(listOf<Output>(Output.NotSaved), closed { groups.fails = true })
    }

    @Test
    fun anAnswerThatIsNotStoredCanBeGivenAgain() {
        groups.fails = true
        val invitation = invitation()
        val notSaved = notSaved(invitation)
        invitation.onDeclineClicked()
        assertEquals(1, notSaved.size)
        assertFalse(invitation.model.value.answering)
        assertEquals(emptyList(), outputs)

        groups.fails = false
        invitation.onJoinClicked()
        assertEquals(listOf<Output>(Output.Joined), outputs)
    }

    @Test
    fun takenBackOnScreenItSaysSoAndOnlyCloses() {
        val invitation = invitation()
        takenBack()
        assertTrue(invitation.model.value.gone)
        invitation.onJoinClicked()
        invitation.onBlockClicked()
        assertEquals(emptyList(), groups.calls)
        assertNull(invitation.dialogSlot.value.child)
        invitation.onCloseClicked()
        assertEquals(listOf<Output>(Output.Closed), outputs)
    }

    /** After a cold start from the notification the keys of the phone come later than the chat. */
    @Test
    fun anInvitationThatCannotBeReadYetIsNotTakenBack() {
        groups.group.value = null
        val invitation = invitation()
        assertFalse(invitation.model.value.gone)
        groups.group.value = group(GroupMembership.Invited)
        assertFalse(invitation.model.value.gone)
        assertEquals("Camp B", invitation.model.value.name)
    }

    /** With texts of an earlier time in the group its chat stays, as removed. */
    @Test
    fun takenBackFromSomebodyRemovedItSaysSoToo() {
        val invitation = invitation()
        groups.group.value = group(GroupMembership.Removed)
        assertTrue(invitation.model.value.gone)
    }

    /** Restored after the app was ended, or opened from an old notification. */
    @Test
    fun oneThatIsGoneAlreadySaysSo() {
        takenBack()
        assertTrue(invitation().model.value.gone)
    }

    @Test
    fun aJoinThatComesTooLateSaysThatItIsGone() {
        groups.joins = false
        val invitation = invitation()
        invitation.onJoinClicked()
        assertTrue(invitation.model.value.gone)
        assertEquals(emptyList(), outputs)
    }

    /** The core ends the invitations of somebody blocked, perhaps before the question has said so. */
    @Test
    fun aBlockClosesItWithoutAnAnswer() {
        val invitation = invitation()
        invitation.onBlockClicked()
        assertEquals(listOf<String?>("Sam"), asked)
        assertNotNull(invitation.dialogSlot.value.child)
        takenBack()
        assertFalse(invitation.model.value.gone)
        blockOutput!!(BlockPeerComponent.Output.Blocked)
        assertNull(invitation.dialogSlot.value.child)
        assertFalse(invitation.model.value.gone)
        assertEquals(listOf<Output>(Output.Closed), outputs)
        assertEquals(emptyList(), groups.calls)
    }

    @Test
    fun aBlockThatIsCancelledOrNotStoredKeepsTheQuestion() {
        val invitation = invitation()
        val notSaved = notSaved(invitation)
        invitation.onBlockClicked()
        blockOutput!!(BlockPeerComponent.Output.Cancelled)
        assertEquals(0, notSaved.size)
        invitation.onBlockClicked()
        blockOutput!!(BlockPeerComponent.Output.NotSaved)
        assertEquals(1, notSaved.size)
        assertFalse(invitation.model.value.answering)
        assertEquals(emptyList(), outputs)
    }

    private fun takenBack() {
        groups.group.value = null
        header.value = null
    }

    private fun notSaved(invitation: InvitationComponent) =
        mutableListOf<Unit>().also { seen ->
            invitation.notSaved.onEach { seen += it }.launchIn(TestScope(UnconfinedTestDispatcher()))
        }
}
