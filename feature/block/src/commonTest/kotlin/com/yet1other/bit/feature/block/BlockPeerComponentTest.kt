package com.yet1other.bit.feature.block

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.chat.DeleteMessagesResult
import com.yet1other.bit.domain.chat.MessageDetails
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.domain.chat.SetReactionsResult
import com.yet1other.bit.domain.group.CreateGroupResult
import com.yet1other.bit.domain.group.Group
import com.yet1other.bit.domain.group.GroupCandidate
import com.yet1other.bit.domain.group.GroupChangeResult
import com.yet1other.bit.domain.group.GroupMember
import com.yet1other.bit.domain.group.GroupMembership
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.group.GroupSummary
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.BlockRepository
import com.yet1other.bit.domain.peer.BlockedPeer
import com.yet1other.bit.domain.peer.Peer
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent.Output
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class BlockPeerComponentTest {

    private val asked = mutableListOf<PeerId>()
    private val stored = CompletableDeferred<Boolean>()
    private val blocks = object : BlockRepository {
        override val blocked: Flow<List<BlockedPeer>> = emptyFlow()
        override suspend fun block(id: PeerId): Boolean {
            asked += id
            return stored.await()
        }
        override suspend fun unblock(id: PeerId): Boolean = error("not here")
    }
    private var chatRows: Flow<List<ChatSummary>> = emptyFlow()
    private val chats = object : ChatRepository {
        override fun chats(): Flow<List<ChatSummary>> = chatRows
        override fun chat(id: ChatId): Flow<ChatHeader?> = emptyFlow()
        override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?): SendResult = error("not here")
        override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>): SetReactionsResult = error("not here")
        override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit
        override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) = Unit
        override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) = Unit
        override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) = Unit
        override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = null
        override suspend fun deleteMessages(chat: ChatId, keys: List<MessageKey>, forEveryone: Boolean): DeleteMessagesResult = error("not here")
    }
    private var members = listOf<PeerId>()
    private var read: CompletableDeferred<Unit>? = null
    private val groups = object : GroupRepository {
        override fun group(chat: ChatId): Flow<Group?> = flow {
            read?.await()
            emit(Group(CAMP, yours = false, members.map { GroupMember(person(it), you = false, creator = false, joined = false, reachable = false) }))
        }
        override fun candidates(chat: ChatId?): Flow<List<GroupCandidate>> = emptyFlow()
        override suspend fun create(name: String, members: Set<PeerId>): CreateGroupResult = error("not here")
        override suspend fun add(chat: ChatId, members: Set<PeerId>): GroupChangeResult = error("not here")
        override suspend fun remove(chat: ChatId, member: PeerId): GroupChangeResult = error("not here")
        override suspend fun rename(chat: ChatId, name: String): GroupChangeResult = error("not here")
        override suspend fun join(chat: ChatId): Boolean = error("not here")
        override suspend fun decline(chat: ChatId) = error("not here")
        override suspend fun leave(chat: ChatId) = error("not here")
    }

    private fun person(id: PeerId) =
        Peer(id, null, Avatar.Letter(color = id.colorIndex), verified = false, favorite = false, blocked = false, lastSeen = null, known = true)

    private val lifecycle = LifecycleRegistry()
    private val outputs = mutableListOf<Output>()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        lifecycle.resume()
    }

    @AfterTest
    fun tearDown() {
        lifecycle.destroy()
        Dispatchers.resetMain()
    }

    private fun question(nickname: String? = "Sam") =
        DefaultBlockPeerComponentFactory(blocks, chats, groups)(DefaultComponentContext(lifecycle), SAM, nickname) { outputs += it }

    @Test
    fun itAsksAboutThePersonByNameOrCode() {
        assertEquals(PeerName("Sam", "7C41"), question().model.value.name)
        assertEquals(PeerName(null, "7C41"), question(nickname = null).model.value.name)
        assertEquals(emptyList(), asked)
    }

    @Test
    fun itSaysWhenYouAreInAGroupTogether() {
        chatRows = flowOf(listOf(ChatSummary(ChatId(5), "", nearby = false, lastMessage = null, lastActivity = Instant.fromEpochMilliseconds(0), group = CAMP)))
        assertFalse(question().model.value.sharesGroup)
        members = listOf(SAM)
        assertTrue(question().model.value.sharesGroup)
        chatRows = flowOf(
            listOf(
                ChatSummary(
                    ChatId(5), "", nearby = false, lastMessage = null, lastActivity = Instant.fromEpochMilliseconds(0),
                    group = CAMP.copy(membership = GroupMembership.Removed),
                ),
            ),
        )
        assertFalse(question().model.value.sharesGroup, "they do not get what you write there")
    }

    @Test
    fun blockWaitsUntilItIsKnownWhetherYouShareAGroup() {
        chatRows = flowOf(listOf(ChatSummary(ChatId(5), "", nearby = false, lastMessage = null, lastActivity = Instant.fromEpochMilliseconds(0), group = CAMP)))
        members = listOf(SAM)
        val gate = CompletableDeferred<Unit>()
        read = gate
        val question = question()
        question.onBlockClicked()
        assertFalse(question.model.value.canBlock)
        assertEquals(emptyList(), asked)

        gate.complete(Unit)
        assertTrue(question.model.value.sharesGroup && question.model.value.canBlock)
        question.onBlockClicked()
        assertEquals(listOf(SAM), asked)
    }

    @Test
    fun itSaysBlockedOnlyOnceThatIsStored() {
        val question = question()
        question.onBlockClicked()
        question.onBlockClicked()
        question.onCancelClicked()

        assertEquals(listOf(SAM), asked)
        assertEquals(emptyList(), outputs)

        stored.complete(true)
        assertEquals(listOf<Output>(Output.Blocked), outputs)
    }

    @Test
    fun itSaysWhenThePhoneCouldNotStoreIt() {
        stored.complete(false)
        question().onBlockClicked()

        assertEquals(listOf<Output>(Output.NotSaved), outputs)
    }

    @Test
    fun cancelBlocksNobody() {
        question().onCancelClicked()

        assertEquals(listOf<Output>(Output.Cancelled), outputs)
        assertEquals(emptyList(), asked)
    }

    private companion object {
        val CAMP = GroupSummary("Camp B", members = 3, reachable = 0, membership = GroupMembership.Member, colorIndex = 3)
        val SAM = PeerId(0x7C41_0000_0000_0001)
    }
}
