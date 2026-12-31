package com.yet1other.bit.feature.groups

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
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
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.domain.group.model.Group
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.domain.group.model.GroupMember
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.BlockRepository
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.BlockedPeer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.avatar.PreviewAvatarPickerComponent
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.block.PreviewBlockPeerComponent
import com.yet1other.bit.feature.groups.info.DefaultGroupInfoComponentFactory
import com.yet1other.bit.feature.groups.info.GroupInfoComponent
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Dialog
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Member
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Notice
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Output
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Sheet
import com.yet1other.bit.feature.groups.info.edit.DefaultEditGroupComponentFactory
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent
import com.yet1other.bit.feature.groups.info.member.DefaultMemberSheetComponentFactory
import com.yet1other.bit.feature.groups.info.member.MemberSheetComponent.Item
import com.yet1other.bit.feature.groups.info.remove.DefaultRemoveMemberComponentFactory
import com.yet1other.bit.feature.groups.info.store.GroupInfoStoreFactory
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent
import com.yet1other.bit.feature.groups.people.PreviewGroupPeopleComponent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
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

@OptIn(ExperimentalCoroutinesApi::class)
class GroupInfoComponentTest {

    private val groups = FakeGroupRepository()
    private val header = MutableStateFlow<ChatHeader?>(ChatHeader(CAMP, ChatKind.Group, nearby = false))
    private val chatRows = MutableStateFlow<List<ChatSummary>>(emptyList())
    private var private: ChatId? = ChatId(8)
    private var stored = true
    private val chats =
        object : ChatRepository {
            override fun chats(): Flow<List<ChatSummary>> = chatRows

            override fun chat(id: ChatId): Flow<ChatHeader?> = header

            override suspend fun privateChat(peer: PeerId): ChatId? = private

            override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?): SendResult =
                error("not here")

            override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>): SetReactionsResult =
                error("not here")

            override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit

            override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) {
                if (!stored) throw NotStoredException(IllegalStateException())
                assertEquals(setOf(CAMP), chats)
                header.value = header.value?.copy(muted = on)
            }

            override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = null

            override suspend fun deleteMessages(
                chat: ChatId,
                keys: List<MessageKey>,
                forEveryone: Boolean,
            ): DeleteMessagesResult = error("not here")
        }

    private val unblocked = mutableListOf<PeerId>()
    private val blocks =
        object : BlockRepository {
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
                DefaultMemberSheetComponentFactory(),
                DefaultEditGroupComponentFactory(groups) { _, start, onOutput ->
                    pickerStart = start
                    pickerOutput = onOutput
                    PreviewAvatarPickerComponent()
                },
                people = { _, group, _, onOutput ->
                    assertEquals(CAMP, group)
                    addOutput = onOutput
                    PreviewGroupPeopleComponent(isNew = false)
                },
                DefaultRemoveMemberComponentFactory(groups),
                block = { _, _, nickname, onOutput ->
                    blockOutput = onOutput
                    PreviewBlockPeerComponent(PeerName(nickname, ""))
                },
            )(DefaultComponentContext(lifecycle, keeper), CAMP) {
                outputs += it
            }
            .also { page -> CoroutineScope(Dispatchers.Main).launch { page.notices.collect { notices += it } } }
    }

    private var blockOutput: ((BlockPeerComponent.Output) -> Unit)? = null
    private var addOutput: ((GroupPeopleComponent.Output) -> Unit)? = null
    private var pickerStart: AvatarPickerComponent.Start? = null
    private var pickerOutput: ((AvatarPickerComponent.Output) -> Unit)? = null

    private fun group(
        yours: Boolean,
        membership: GroupMembership = GroupMembership.Member,
        members: Int = 3,
        alexBlocked: Boolean = false,
    ) =
        Group(
            GroupSummary(
                "Camp B",
                members,
                invited = 0,
                reachable = 1,
                membership = membership,
                avatar = Avatar.Letter(3),
            ),
            yours,
            listOf(
                GroupMember(sam, you = yours, creator = true, joined = true, reachable = true),
                GroupMember(
                    alex.copy(blocked = alexBlocked, verified = true),
                    you = !yours,
                    creator = false,
                    joined = true,
                    reachable = true,
                ),
                GroupMember(nino, you = false, creator = false, joined = false, reachable = false),
            ),
            defaultAvatar = Avatar.Letter(3),
        )

    private fun GroupInfoComponent.sheet() = sheetSlot.value.child?.instance

    private fun GroupInfoComponent.items(id: PeerId): List<Item> {
        onMemberClicked(id)
        return assertIs<Sheet.Member>(sheet()).component.model.value.items
    }

    private fun GroupInfoComponent.choose(id: PeerId, item: Item) {
        onMemberClicked(id)
        assertIs<Sheet.Member>(sheet()).component.onItemClicked(item)
        assertNull(sheet())
    }

    private fun GroupInfoComponent.edit(): EditGroupComponent = assertIs<Sheet.Edit>(sheet()).component

    @Test
    fun itShowsTheGroupAndItsMembersByWhereTheyAre() {
        val page = page()
        assertEquals("", page.model.value.name)
        groups.group.value = group(yours = true)
        val model = page.model.value
        assertEquals("Camp B" to 3, model.name to model.members)
        assertEquals(sam.id to true, model.you?.let { it.id to it.creator })
        assertEquals(false, model.you?.near, "you are not in reach of yourself")
        assertEquals(listOf(alex.id), model.inArea.map { it.id })
        assertEquals(emptyList(), model.outOfRange)
        assertEquals(listOf(nino.id to Member.State.Invited(arrived = null)), model.invited.map { it.id to it.state })
        assertNull(model.creatorWhoLeft)
    }

    @Test
    fun theCreatorCanChangeTheGroupAndNobodyElse() {
        groups.group.value = group(yours = false)
        val page = page()
        page.onAddClicked()
        page.onEditClicked()
        page.onAvatarClicked()
        assertNull(page.sheet())
        assertEquals(listOf(Item.MessagePrivately, Item.ViewProfile, Item.Block), page.items(sam.id))

        groups.group.value = group(yours = true)
        assertEquals(listOf(Item.MessagePrivately, Item.ViewProfile, Item.Block, Item.Remove), page.items(alex.id))
        assertEquals(
            listOf(Item.ViewProfile, Item.Block, Item.CancelInvitation),
            page.items(nino.id),
            "they have to answer the invitation first",
        )
    }

    @Test
    fun peopleAreAddedInASheet() {
        groups.group.value = group(yours = true)
        val page = page()
        page.onAddClicked()
        assertIs<Sheet.Add>(page.sheet())
        addOutput!!(GroupPeopleComponent.Output.Closed)
        assertNull(page.sheet())
        assertEquals(emptyList(), notices)

        page.onAddClicked()
        addOutput!!(GroupPeopleComponent.Output.Invited(listOf(alex.name)))
        assertNull(page.sheet())
        assertEquals(listOf<Notice>(Notice.Invited(listOf(alex.name))), notices)
    }

    @Test
    fun yourOwnRowOpensNothingAndAFullGroupTakesNobody() {
        groups.group.value = group(yours = true, members = GroupLimits.MAX_MEMBERS)
        val page = page()
        page.onMemberClicked(sam.id)
        assertNull(page.sheet())
        assertTrue(page.model.value.full)
        page.onAddClicked()
        assertNull(page.sheet())
    }

    @Test
    fun anInvitationIsCancelledAtOnce() {
        groups.group.value = group(yours = true)
        val page = page()
        page.choose(nino.id, Item.CancelInvitation)
        assertNull(page.dialogSlot.value.child)
        assertEquals(listOf("remove ${nino.id.code}"), groups.calls)
        groups.changed = GroupChangeResult.NotStored
        page.choose(nino.id, Item.CancelInvitation)
        groups.changed = GroupChangeResult.NotAllowed
        page.choose(nino.id, Item.CancelInvitation)
        assertEquals(listOf<Notice>(Notice.InvitationCancelled, Notice.NotSaved, Notice.NotPossible), notices)
    }

    @Test
    fun whoJoinsWhileTheirSheetIsOpenIsNotRemovedWithoutAQuestion() {
        val before = group(yours = true)
        groups.group.value = before
        val page = page()
        page.onMemberClicked(nino.id)
        val sheet = assertIs<Sheet.Member>(page.sheetSlot.value.child?.instance).component
        groups.group.value =
            before.copy(members = before.members.map { if (it.peer.id == nino.id) it.copy(joined = true) else it })
        sheet.onItemClicked(Item.CancelInvitation)
        assertEquals(emptyList(), groups.calls)
        assertIs<Dialog.Remove>(page.dialogSlot.value.child?.instance)
    }

    @Test
    fun nobodyIsTheCreatorOfAGroupItsCreatorLeft() {
        groups.group.value = group(yours = false).let { it.copy(members = it.members.drop(1), creatorWhoLeft = sam) }
        val page = page()
        assertEquals(sam.name, page.model.value.creatorWhoLeft)
        assertFalse(page.model.value.canAdd)
    }

    @Test
    fun searchIsTheChats() {
        groups.group.value = group(yours = false)
        page().onSearchClicked()
        assertEquals(listOf<Output>(Output.Search), outputs)
    }

    @Test
    fun removingIsAskedFirst() {
        groups.group.value = group(yours = true)
        val page = page()
        page.choose(alex.id, Item.Remove)
        val question = assertIs<Dialog.Remove>(page.dialogSlot.value.child?.instance).component
        assertEquals(alex.name, question.model.value.name)
        assertEquals(emptyList(), groups.calls)

        groups.changed = GroupChangeResult.NotStored
        question.onRemoveClicked()
        assertTrue(question.model.value.notSaved)
        groups.changed = GroupChangeResult.Done
        question.onRemoveClicked()
        assertNull(page.dialogSlot.value.child)
        assertEquals(List(2) { "remove ${alex.id.code}" }, groups.calls)

        groups.changed = GroupChangeResult.NotAllowed
        page.choose(alex.id, Item.Remove)
        assertIs<Dialog.Remove>(page.dialogSlot.value.child?.instance).component.onRemoveClicked()
        assertNull(page.dialogSlot.value.child)
        assertEquals(listOf<Notice>(Notice.Removed(alex.name), Notice.NotPossible), notices)
    }

    @Test
    fun theNameAndTheAvatarAreSavedTogether() {
        groups.group.value = group(yours = true)
        val page = page()
        page.onEditClicked()
        val edit = page.edit()
        edit.onNameChanged("   ")
        edit.onSaveClicked()
        assertEquals(EditGroupComponent.Hint.Missing, edit.model.value.hint)
        edit.onNameChanged("a".repeat(60))
        assertEquals(
            "a".repeat(GroupLimits.MAX_NAME_BYTES) to EditGroupComponent.Hint.Longest,
            edit.model.value.name to edit.model.value.hint,
        )
        edit.onNameChanged("Camp C ")
        edit.onAvatarClicked()
        assertEquals(
            AvatarPickerComponent.Start(
                "Camp C",
                Avatar.Letter(3),
                default = Avatar.Letter(3),
                AvatarPickerComponent.Owner.Group,
            ),
            pickerStart,
        )
        pickerOutput!!(AvatarPickerComponent.Output.Chosen(Avatar.Emoji(5, 6)))
        // A second tap on the picker that is leaving.
        pickerOutput!!(AvatarPickerComponent.Output.Dismissed)
        pickerOutput!!(AvatarPickerComponent.Output.Chosen(Avatar.Emoji(5, 6)))
        assertEquals(EditGroupComponent.Step.Form, edit.stack.value.active.instance)
        assertEquals(emptyList(), groups.calls)

        edit.onSaveClicked()
        assertEquals(listOf("rename Camp C", "avatar ${Avatar.Emoji(5, 6)}"), groups.calls)
        assertNull(page.sheet())
        assertEquals(listOf<Notice>(Notice.Changed), notices)
    }

    @Test
    fun saveWithoutAChangeOnlyCloses() {
        groups.group.value = group(yours = true)
        val page = page()
        page.onEditClicked()
        page.edit().onSaveClicked()
        assertNull(page.sheet())
        assertEquals(emptyList(), groups.calls)
        assertEquals(emptyList(), notices)
    }

    /** From the avatar of the page there is no form behind the picker, unless it could not be stored. */
    @Test
    fun theAvatarOfThePageOpensThePickerAtOnce() {
        groups.group.value = group(yours = true).copy(defaultAvatar = Avatar.Shape(1, 1))
        val page = page()
        page.onAvatarClicked()
        pickerOutput!!(AvatarPickerComponent.Output.Dismissed)
        assertNull(page.sheet())

        page.onAvatarClicked()
        groups.changed = GroupChangeResult.NotStored
        pickerOutput!!(AvatarPickerComponent.Output.Chosen(Avatar.Shape(1, 1)))
        val edit = page.edit()
        assertEquals(EditGroupComponent.Step.Form, edit.stack.value.active.instance)
        assertTrue(edit.model.value.notSaved)
        groups.changed = GroupChangeResult.Done
        edit.onSaveClicked()
        assertEquals(List(2) { "avatar null" }, groups.calls, "the default is stored as no choice")
        assertEquals(listOf<Notice>(Notice.AvatarChanged), notices)
    }

    @Test
    fun anEditOutlivesTheProcessAndTheSheetOfAMemberDoesNot() {
        groups.group.value = group(yours = true)
        val page = page()
        page.onEditClicked()
        page.edit().onNameChanged("Camp C")
        page.edit().onAvatarClicked()
        val edit = page(saved = keeper.save()).edit()
        assertEquals("Camp C", edit.model.value.name)
        assertIs<EditGroupComponent.Step.Avatar>(edit.stack.value.active.instance)
        edit.onBackClicked()
        assertEquals(EditGroupComponent.Step.Form, edit.stack.value.active.instance)

        val other = page()
        other.onMemberClicked(alex.id)
        assertNull(page(saved = keeper.save()).sheet())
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
        assertEquals(listOf<Notice>(Notice.NoPrivateChat), notices)
    }

    @Test
    fun blockingIsAskedAndUnblockingIsNot() {
        groups.group.value = group(yours = true)
        val page = page()
        page.choose(alex.id, Item.Block)
        assertIs<Dialog.Block>(page.dialogSlot.value.child?.instance)
        blockOutput!!(BlockPeerComponent.Output.NotSaved)
        assertNull(page.dialogSlot.value.child)
        assertEquals(listOf<Notice>(Notice.NotSaved), notices)

        groups.group.value = group(yours = true, alexBlocked = true)
        assertFalse(page.model.value.inArea.single().verified)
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
        assertEquals(listOf<Notice>(Notice.NotSaved), notices)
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
