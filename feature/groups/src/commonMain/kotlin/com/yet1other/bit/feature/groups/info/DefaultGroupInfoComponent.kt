package com.yet1other.bit.feature.groups.info

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Dialog
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Member
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Notice
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Output
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Sheet
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent
import com.yet1other.bit.feature.groups.info.mapper.toModel
import com.yet1other.bit.feature.groups.info.member.MemberSheetComponent
import com.yet1other.bit.feature.groups.info.member.MemberSheetComponent.Item
import com.yet1other.bit.feature.groups.info.remove.RemoveMemberComponent
import com.yet1other.bit.feature.groups.info.store.GroupInfoStore
import com.yet1other.bit.feature.groups.info.store.GroupInfoStoreFactory
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent
import dev.zacsweers.metro.Inject
import kotlin.time.Clock
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

internal class DefaultGroupInfoComponent(
    componentContext: ComponentContext,
    storeFactory: GroupInfoStoreFactory,
    private val memberSheet: MemberSheetComponent.Factory,
    private val edit: EditGroupComponent.Factory,
    private val people: GroupPeopleComponent.Factory,
    private val remove: RemoveMemberComponent.Factory,
    private val block: BlockPeerComponent.Factory,
    private val group: ChatId,
    private val onOutput: (Output) -> Unit,
) : GroupInfoComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create(group) }

    private val zone
        get() = TimeZone.currentSystemDefault()

    override val model: Value<GroupInfoComponent.Model> = store.asValue().map { it.toModel(zone, Clock.System.now()) }

    private val noticeEvents =
        MutableSharedFlow<Notice>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val notices: Flow<Notice> = noticeEvents

    private val sheets = SlotNavigation<SheetConfig>()

    /**
     * The sheet of a member is not saved: what is in it depends on the group, which a restored page has not read yet.
     */
    override val sheetSlot: Value<ChildSlot<*, Sheet>> =
        childSlot(
            source = sheets,
            saveConfiguration = { config ->
                config
                    ?.takeIf { it !is SheetConfig.Member }
                    ?.let { SerializableContainer(it, SheetConfig.serializer()) }
            },
            restoreConfiguration = { it.consume(SheetConfig.serializer()) },
            key = "sheet",
            handleBackButton = true,
            childFactory = ::sheet,
        )

    private val dialogs = SlotNavigation<DialogConfig>()

    override val dialogSlot: Value<ChildSlot<*, Dialog>> =
        childSlot(
            source = dialogs,
            serializer = DialogConfig.serializer(),
            key = "dialog",
            handleBackButton = false,
            childFactory = ::dialog,
        )

    init {
        coroutineScope().launch { store.labels.collect(::onLabel) }
    }

    private fun onLabel(label: GroupInfoStore.Label) {
        when (label) {
            GroupInfoStore.Label.Ended -> onOutput(Output.Back)
            GroupInfoStore.Label.NotSaved -> noticeEvents.tryEmit(Notice.NotSaved)
            GroupInfoStore.Label.NotPossible -> noticeEvents.tryEmit(Notice.NotPossible)
            GroupInfoStore.Label.InvitationCancelled -> noticeEvents.tryEmit(Notice.InvitationCancelled)
            GroupInfoStore.Label.NoPrivateChat -> noticeEvents.tryEmit(Notice.NoPrivateChat)
            is GroupInfoStore.Label.OpenProfile -> onOutput(Output.OpenProfile(label.chat))
            is GroupInfoStore.Label.OpenChat -> onOutput(Output.OpenChat(label.chat))
        }
    }

    override fun onBackClicked() = onOutput(Output.Back)

    override fun onMuteClicked() = store.accept(GroupInfoStore.Intent.ToggleMute)

    override fun onSearchClicked() = onOutput(Output.Search)

    override fun onAddClicked() {
        if (model.value.canAdd) sheets.activate(SheetConfig.Add)
    }

    override fun onEditClicked() = edit(avatarOnly = false)

    override fun onAvatarClicked() = edit(avatarOnly = true)

    private fun edit(avatarOnly: Boolean) {
        val group = store.state.group?.takeIf { it.yours } ?: return
        sheets.activate(
            SheetConfig.Edit(
                EditGroupComponent.Start(group.summary.name, group.summary.avatar, group.defaultAvatar, avatarOnly),
            ),
        )
    }

    override fun onLeaveClicked() = onOutput(Output.Leave)

    override fun onMemberClicked(id: PeerId) {
        val now = model.value
        val member = (now.invited + now.inArea + now.outOfRange).firstOrNull { it.id == id } ?: return
        sheets.activate(SheetConfig.Member(id.value, MemberSheetComponent.Model(member, itemsFor(member))))
    }

    private fun itemsFor(member: Member): List<Item> {
        val joined = member.state is Member.State.Joined
        return listOfNotNull(
            Item.MessagePrivately.takeIf { joined },
            Item.ViewProfile,
            if (member.blocked) Item.Unblock else Item.Block,
            (if (joined) Item.Remove else Item.CancelInvitation).takeIf { model.value.yours },
        )
    }

    private fun onItem(member: Member, item: Item) {
        when (item) {
            Item.ViewProfile -> store.accept(GroupInfoStore.Intent.OpenPrivate(member.id, profile = true))
            Item.MessagePrivately -> store.accept(GroupInfoStore.Intent.OpenPrivate(member.id, profile = false))
            Item.Remove -> dialogs.activate(DialogConfig.Remove(member.id.value, member.name.nickname))
            // Not asked first: they can be invited again. The sheet shows them as they were, and who has joined
            // meanwhile is removed.
            Item.CancelInvitation ->
                if (hasJoined(member.id)) onItem(member, Item.Remove)
                else store.accept(GroupInfoStore.Intent.CancelInvitation(member.id))
            Item.Block -> dialogs.activate(DialogConfig.Block(member.id.value, member.name.nickname))
            Item.Unblock -> store.accept(GroupInfoStore.Intent.Unblock(member.id))
        }
    }

    private fun hasJoined(id: PeerId) = store.state.group?.members.orEmpty().any { it.peer.id == id && it.joined }

    private fun sheet(config: SheetConfig, context: ComponentContext): Sheet =
        when (config) {
            is SheetConfig.Member -> {
                val model = checkNotNull(config.model) { "it is never restored" }
                Sheet.Member(
                    memberSheet(context, model) { output ->
                        sheets.dismiss()
                        if (output is MemberSheetComponent.Output.ItemClicked) onItem(model.member, output.item)
                    },
                )
            }
            is SheetConfig.Edit ->
                Sheet.Edit(
                    edit(context, group, config.start) { output ->
                        sheets.dismiss()
                        when (output) {
                            EditGroupComponent.Output.Closed -> Unit
                            EditGroupComponent.Output.Changed -> noticeEvents.tryEmit(Notice.Changed)
                            EditGroupComponent.Output.AvatarChanged -> noticeEvents.tryEmit(Notice.AvatarChanged)
                            EditGroupComponent.Output.NotSaved -> noticeEvents.tryEmit(Notice.NotSaved)
                            EditGroupComponent.Output.NotPossible -> noticeEvents.tryEmit(Notice.NotPossible)
                        }
                    },
                )
            SheetConfig.Add ->
                Sheet.Add(
                    people(context, group, emptySet()) { output ->
                        when (output) {
                            GroupPeopleComponent.Output.Closed -> sheets.dismiss()
                            is GroupPeopleComponent.Output.Invited -> {
                                sheets.dismiss()
                                noticeEvents.tryEmit(Notice.Invited(output.people))
                            }
                            is GroupPeopleComponent.Output.NotInvited -> {
                                sheets.dismiss()
                                noticeEvents.tryEmit(
                                    when (output.why) {
                                        GroupPeopleComponent.Notice.NotSaved -> Notice.NotSaved
                                        GroupPeopleComponent.Notice.NotPossible -> Notice.NotPossible
                                    },
                                )
                            }
                            is GroupPeopleComponent.Output.ChosenChanged,
                            GroupPeopleComponent.Output.Next -> Unit // Of a new group.
                        }
                    },
                )
        }

    private fun dialog(config: DialogConfig, context: ComponentContext): Dialog =
        when (config) {
            is DialogConfig.Remove ->
                Dialog.Remove(
                    remove(context, group, PeerId(config.id), config.nickname) { output ->
                        dialogs.dismiss()
                        when (output) {
                            RemoveMemberComponent.Output.Cancelled -> Unit
                            RemoveMemberComponent.Output.Removed ->
                                noticeEvents.tryEmit(Notice.Removed(PeerName(config.nickname, PeerId(config.id).code)))
                            RemoveMemberComponent.Output.NotPossible -> noticeEvents.tryEmit(Notice.NotPossible)
                        }
                    },
                )
            is DialogConfig.Block ->
                Dialog.Block(
                    block(context, PeerId(config.id), config.nickname) { output ->
                        dialogs.dismiss()
                        if (output == BlockPeerComponent.Output.NotSaved) noticeEvents.tryEmit(Notice.NotSaved)
                    },
                )
        }

    @Serializable
    private sealed interface SheetConfig {
        /** [model] is not saved, and so neither is this. */
        @Serializable
        data class Member(val id: Long, @Transient val model: MemberSheetComponent.Model? = null) : SheetConfig

        @Serializable data class Edit(val start: EditGroupComponent.Start) : SheetConfig

        @Serializable data object Add : SheetConfig
    }

    @Serializable
    private sealed interface DialogConfig {
        @Serializable data class Remove(val id: Long, val nickname: String?) : DialogConfig

        @Serializable data class Block(val id: Long, val nickname: String?) : DialogConfig
    }
}

@Inject
internal class DefaultGroupInfoComponentFactory(
    private val storeFactory: GroupInfoStoreFactory,
    private val memberSheet: MemberSheetComponent.Factory,
    private val edit: EditGroupComponent.Factory,
    private val people: GroupPeopleComponent.Factory,
    private val remove: RemoveMemberComponent.Factory,
    private val block: BlockPeerComponent.Factory,
) : GroupInfoComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        group: ChatId,
        onOutput: (Output) -> Unit,
    ): GroupInfoComponent =
        DefaultGroupInfoComponent(
            componentContext,
            storeFactory,
            memberSheet,
            edit,
            people,
            remove,
            block,
            group,
            onOutput,
        )
}
