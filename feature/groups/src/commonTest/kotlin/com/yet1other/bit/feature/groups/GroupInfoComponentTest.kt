package com.yet1other.bit.feature.groups

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.chat.DeleteMessagesResult
import com.yet1other.bit.domain.chat.MessageDetails
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.domain.chat.SetReactionsResult
import com.yet1other.bit.domain.group.Group
import com.yet1other.bit.domain.group.GroupChangeResult
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.domain.group.GroupMember
import com.yet1other.bit.domain.group.GroupMembership
import com.yet1other.bit.domain.group.GroupSummary
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.BlockRepository
import com.yet1other.bit.domain.peer.BlockedPeer
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.block.PreviewBlockPeerComponent
import com.yet1other.bit.feature.groups.info.DefaultGroupInfoComponentFactory
import com.yet1other.bit.feature.groups.info.GroupInfoComponent
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Dialog
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Notice
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Output
import com.yet1other.bit.feature.groups.info.member.DefaultMemberMenuComponentFactory
import com.yet1other.bit.feature.groups.info.member.MemberMenuComponent.Item
import com.yet1other.bit.feature.groups.info.remove.DefaultRemoveMemberComponentFactory
import com.yet1other.bit.feature.groups.info.rename.DefaultRenameGroupComponentFactory
import com.yet1other.bit.feature.groups.info.store.GroupInfoStoreFactory
import com.yet1other.bit.feature.groups.invite.InviteComponent
import com.yet1other.bit.feature.groups.invite.PreviewInviteComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class GroupInfoComponentTest {

    private val groups = FakeGroupRepository()
    private val header = MutableStateFlow<ChatHeader?>(ChatHeader(CAMP, ChatKind.Group, nearby = false))
    private val chatRows = MutableStateFlow<List<ChatSummary>>(emptyList())
    private var private: ChatId? = ChatId(8)
    private var stored = true
    private val chats = object : ChatRepository {
        override fun chats(): Flow<List<ChatSummary>> = chatRows
        override fun chat(id: ChatId): Flow<ChatHeader?> = header
        override suspend fun privateChat(peer: PeerId): ChatId? = private
        override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?): SendResult = error("not here")
        override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>): SetReactionsResult = error("not here")
        override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit
        override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) = Unit
        override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) = Unit
        override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) {
            if (!stored) throw NotStoredException(IllegalStateException())
            assertEquals(setOf(CAMP), chats)
            header.value = header.value?.copy(muted = on)
        }
        override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = null
        override suspend fun deleteMessages(chat: ChatId, keys: List<MessageKey>, forEveryone: Boolean): DeleteMessagesResult = error("not here")
    }

    private val unblocked = mutableListOf<PeerId>()
    private val blocks = object : BlockRepository {
        override val blocked: Flow<List<BlockedPeer>> = emptyFlow()
        override suspend fun block(id: PeerId): Boolean = error("the question blocks")
        override suspend fun unblock(id: PeerId): Boolean = stored.also { unblocked += id }
    }
    private val lifecycle = LifecycleRegistry()
    private var keeper = StateKeeperDispatcher()
    private val outputs = mutableListOf<Output>()
    private val notices = mutableListOf<Notice>()

    private val sam = peer(0x7C41, "Sam")
    private val alex = peer(0xB71C, "Alex")
    private val nino = peer(0x3F2A, "Nino")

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

    private fun page(saved: SerializableContainer? = null): GroupInfoComponent {
        keeper = StateKeeperDispatcher(saved)
        return DefaultGroupInfoComponentFactory(
            GroupInfoStoreFactory(DefaultStoreFactory(), groups, chats, blocks),
            DefaultMemberMenuComponentFactory(),
            DefaultRenameGroupComponentFactory(groups),
            DefaultRemoveMemberComponentFactory(groups),
            block = { _, _, nickname, onOutput -> blockOutput = onOutput; PreviewBlockPeerComponent(PeerName(nickname, "")) },
            invite = { _, group, onOutput -> assertEquals(CAMP, group); inviteOutput = onOutput; PreviewInviteComponent(isNew = false) },
        )(DefaultComponentContext(lifecycle, keeper), CAMP) { outputs += it }
            .also { page -> CoroutineScope(Dispatchers.Main).launch { page.notices.collect { notices += it } } }
    }

    private var blockOutput: ((BlockPeerComponent.Output) -> Unit)? = null
    private var inviteOutput: ((InviteComponent.Output) -> Unit)? = null

    private fun group(yours: Boolean, membership: GroupMembership = GroupMembership.Member, members: Int = 3, alexBlocked: Boolean = false) = Group(
        GroupSummary("Camp B", members, invited = 0, reachable = 1, membership = membership, avatar = Avatar.Letter(3)),
        yours,
        listOf(
            GroupMember(sam, you = yours, creator = true, joined = true, reachable = true),
            GroupMember(alex.copy(blocked = alexBlocked, verified = true), you = !yours, creator = false, joined = true, reachable = true),
            GroupMember(nino, you = false, creator = false, joined = false, reachable = false),
        ),
        defaultAvatar = Avatar.Letter(3),
    )

    private fun GroupInfoComponent.items(id: PeerId): List<Item> {
        onMemberClicked(id)
        return assertNotNull(menuSlot.value.child).instance.component.model.value.items
    }

    private fun GroupInfoComponent.choose(id: PeerId, item: Item) {
        onMemberClicked(id)
        assertNotNull(menuSlot.value.child).instance.component.onItemClicked(item)
        assertNull(menuSlot.value.child)
    }

    @Test
    fun itShowsTheGroupAndItsMembers() {
        val page = page()
        assertEquals("", page.model.value.name)
        groups.group.value = group(yours = true)
        val model = page.model.value
        assertEquals(listOf("Camp B", 3, 1), listOf(model.name, model.members, model.reachable))
        assertEquals(listOf(true, false, false), model.people.map { it.creator })
        assertEquals(listOf(true, true, false), model.people.map { it.joined })
        assertEquals(listOf(false, true, false), model.people.map { it.reachable }, "you are not in reach of yourself")
    }

    @Test
    fun theCreatorCanChangeTheGroupAndNobodyElse() {
        groups.group.value = group(yours = false)
        val page = page()
        page.onAddClicked()
        page.onRenameClicked()
        assertNull(page.pageSlot.value.child)
        assertNull(page.dialogSlot.value.child)
        assertEquals(listOf(Item.ViewProfile, Item.MessagePrivately, Item.Block), page.items(sam.id))

        groups.group.value = group(yours = true)
        assertEquals(listOf(Item.ViewProfile, Item.MessagePrivately, Item.Remove, Item.Block), page.items(alex.id))
        assertEquals(listOf(Item.ViewProfile, Item.MessagePrivately, Item.TakeBack, Item.Block), page.items(nino.id))
        page.onAddClicked()
        assertNotNull(page.pageSlot.value.child)
        inviteOutput!!(InviteComponent.Output.Done(CAMP))
        assertNull(page.pageSlot.value.child)
    }

    @Test
    fun yourOwnRowOpensNothingAndAFullGroupTakesNobody() {
        groups.group.value = group(yours = true, members = GroupLimits.MAX_MEMBERS)
        val page = page()
        page.onMemberClicked(sam.id)
        assertNull(page.menuSlot.value.child)
        assertTrue(page.model.value.full)
        page.onAddClicked()
        assertNull(page.pageSlot.value.child)
    }

    @Test
    fun removingIsAskedFirst() {
        groups.group.value = group(yours = true)
        val page = page()
        page.choose(alex.id, Item.Remove)
        val question = assertIs<Dialog.Remove>(page.dialogSlot.value.child?.instance).component
        assertEquals(PeerName("Alex", alex.id.code) to false, question.model.value.name to question.model.value.invited)
        assertEquals(emptyList(), groups.calls)

        groups.changed = GroupChangeResult.NotStored
        question.onRemoveClicked()
        assertTrue(question.model.value.notSaved)
        groups.changed = GroupChangeResult.Done
        question.onRemoveClicked()
        assertNull(page.dialogSlot.value.child)
        assertEquals(List(2) { "remove ${alex.id.code}" }, groups.calls)

        page.choose(nino.id, Item.TakeBack)
        val takeBack = assertIs<Dialog.Remove>(page.dialogSlot.value.child?.instance).component
        assertTrue(takeBack.model.value.invited)
        groups.changed = GroupChangeResult.NotAllowed
        takeBack.onRemoveClicked()
        assertNull(page.dialogSlot.value.child)
        assertEquals(listOf(Notice.NotPossible), notices)
    }

    @Test
    fun renamingTakesOnlyAnotherNameThatFits() {
        groups.group.value = group(yours = true)
        val page = page()
        page.onRenameClicked()
        val rename = assertIs<Dialog.Rename>(page.dialogSlot.value.child?.instance).component
        assertEquals("Camp B", rename.model.value.name)
        assertFalse(rename.model.value.canSave)
        rename.onNameChanged("   ")
        rename.onSaveClicked()
        rename.onNameChanged("a".repeat(60))
        assertEquals(GroupLimits.MAX_NAME_BYTES, rename.model.value.name.length)
        assertEquals(0, rename.model.value.left)
        assertEquals(emptyList(), groups.calls)

        rename.onNameChanged("Camp C")
        val restored = page(saved = keeper.save())
        assertEquals("Camp C", assertIs<Dialog.Rename>(restored.dialogSlot.value.child?.instance).component.model.value.name)
        rename.onSaveClicked()
        assertEquals(listOf("rename Camp C"), groups.calls)
        assertNull(page.dialogSlot.value.child)
    }

    @Test
    fun aMemberOpensAsAnAuthorDoes() {
        groups.group.value = group(yours = true)
        val page = page()
        page.choose(alex.id, Item.ViewProfile)
        page.choose(alex.id, Item.MessagePrivately)
        assertEquals(listOf(Output.OpenProfile(ChatId(8)), Output.OpenChat(ChatId(8))), outputs)
        private = null
        page.choose(alex.id, Item.MessagePrivately)
        assertEquals(listOf(Notice.NoPrivateChat), notices)
    }

    @Test
    fun blockingIsAskedAndUnblockingIsNot() {
        groups.group.value = group(yours = true)
        val page = page()
        page.choose(alex.id, Item.Block)
        assertIs<Dialog.Block>(page.dialogSlot.value.child?.instance)
        blockOutput!!(BlockPeerComponent.Output.NotSaved)
        assertNull(page.dialogSlot.value.child)
        assertEquals(listOf(Notice.NotSaved), notices)

        groups.group.value = group(yours = true, alexBlocked = true)
        assertFalse(page.model.value.people.single { it.id == alex.id }.verified)
        assertTrue(Item.Unblock in page.items(alex.id))
        page.choose(alex.id, Item.Unblock)
        assertEquals(listOf(alex.id), unblocked)
    }

    @Test
    fun muteIsToldWhenItIsNotStored() {
        groups.group.value = group(yours = false)
        val page = page()
        page.onMuteClicked()
        assertTrue(page.model.value.muted)
        page.onMuteClicked()
        assertFalse(page.model.value.muted)
        stored = false
        page.onMuteClicked()
        assertEquals(listOf(Notice.NotSaved), notices)
    }

    @Test
    fun thePageClosesWhenTheGroupEndsForYou() {
        groups.group.value = group(yours = false)
        val page = page()
        page.onLeaveClicked()
        assertEquals(listOf<Output>(Output.Leave), outputs)
        groups.group.value = group(yours = false, membership = GroupMembership.Removed)
        assertEquals(listOf(Output.Leave, Output.Back), outputs)
    }

    private companion object {
        val CAMP = ChatId(5)
    }
}
