package com.yet1other.bit.feature.groups.info

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Dialog
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Member
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.MemberMenu
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Notice
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Output
import com.yet1other.bit.feature.groups.info.mapper.toModel
import com.yet1other.bit.feature.groups.info.member.MemberMenuComponent
import com.yet1other.bit.feature.groups.info.member.MemberMenuComponent.Item
import com.yet1other.bit.feature.groups.info.remove.RemoveMemberComponent
import com.yet1other.bit.feature.groups.info.rename.RenameGroupComponent
import com.yet1other.bit.feature.groups.info.store.GroupInfoStore
import com.yet1other.bit.feature.groups.info.store.GroupInfoStoreFactory
import com.yet1other.bit.feature.groups.invite.InviteComponent
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer

internal class DefaultGroupInfoComponent(
    componentContext: ComponentContext,
    storeFactory: GroupInfoStoreFactory,
    private val menu: MemberMenuComponent.Factory,
    private val rename: RenameGroupComponent.Factory,
    private val remove: RemoveMemberComponent.Factory,
    private val block: BlockPeerComponent.Factory,
    private val invite: InviteComponent.Factory,
    private val group: ChatId,
    private val onOutput: (Output) -> Unit,
) : GroupInfoComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create(group) }

    override val model: Value<GroupInfoComponent.Model> = store.asValue().map { it.toModel(group) }

    private val noticeEvents = MutableSharedFlow<Notice>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val notices: Flow<Notice> = noticeEvents

    private val menus = SlotNavigation<Person>()

    /** Not saved: what is in it depends on the group, which a restored page has not read yet. */
    override val menuSlot: Value<ChildSlot<*, MemberMenu>> =
        childSlot(source = menus, serializer = null, key = "menu", handleBackButton = true) { person, context ->
            MemberMenu(
                PeerId(person.id),
                menu(context, person.name, person.items) { output ->
                    menus.dismiss()
                    if (output is MemberMenuComponent.Output.ItemClicked) onItem(person, output.item)
                },
            )
        }

    private val dialogs = SlotNavigation<DialogConfig>()

    override val dialogSlot: Value<ChildSlot<*, Dialog>> =
        childSlot(source = dialogs, serializer = DialogConfig.serializer(), key = "dialog", handleBackButton = false, childFactory = ::dialog)

    private val pages = SlotNavigation<Unit>()

    override val pageSlot: Value<ChildSlot<*, InviteComponent>> =
        childSlot(source = pages, serializer = Unit.serializer(), key = "page", handleBackButton = true) { _, context ->
            invite(context, group) { pages.dismiss() }
        }

    init {
        coroutineScope().launch { store.labels.collect(::onLabel) }
    }

    private fun onLabel(label: GroupInfoStore.Label) {
        when (label) {
            GroupInfoStore.Label.Ended -> onOutput(Output.Back)
            GroupInfoStore.Label.NotSaved -> noticeEvents.tryEmit(Notice.NotSaved)
            GroupInfoStore.Label.NoPrivateChat -> noticeEvents.tryEmit(Notice.NoPrivateChat)
            is GroupInfoStore.Label.OpenProfile -> onOutput(Output.OpenProfile(label.chat))
            is GroupInfoStore.Label.OpenChat -> onOutput(Output.OpenChat(label.chat))
        }
    }

    override fun onBackClicked() = onOutput(Output.Back)

    override fun onMuteClicked() = store.accept(GroupInfoStore.Intent.ToggleMute)

    override fun onAddClicked() {
        if (model.value.yours && !model.value.full) pages.activate(Unit)
    }

    override fun onRenameClicked() {
        if (model.value.yours) dialogs.activate(DialogConfig.Rename(model.value.name))
    }

    override fun onLeaveClicked() = onOutput(Output.Leave)

    override fun onMemberClicked(id: PeerId) {
        val member = model.value.people.firstOrNull { it.id == id && !it.you } ?: return
        menus.activate(Person(id.value, member.name.nickname, itemsFor(member)))
    }

    private fun itemsFor(member: Member) = listOfNotNull(
        Item.ViewProfile,
        Item.MessagePrivately,
        (if (member.joined) Item.Remove else Item.TakeBack).takeIf { model.value.yours },
        if (member.blocked) Item.Unblock else Item.Block,
    )

    private fun onItem(person: Person, item: Item) {
        val id = PeerId(person.id)
        when (item) {
            Item.ViewProfile -> store.accept(GroupInfoStore.Intent.OpenPrivate(id, profile = true))
            Item.MessagePrivately -> store.accept(GroupInfoStore.Intent.OpenPrivate(id, profile = false))
            Item.Remove, Item.TakeBack -> dialogs.activate(DialogConfig.Remove(person.id, person.nickname, invited = item == Item.TakeBack))
            Item.Block -> dialogs.activate(DialogConfig.Block(person.id, person.nickname))
            Item.Unblock -> store.accept(GroupInfoStore.Intent.Unblock(id))
        }
    }

    private fun dialog(config: DialogConfig, context: ComponentContext): Dialog = when (config) {
        is DialogConfig.Rename -> Dialog.Rename(
            rename(context, group, config.name) { output ->
                dialogs.dismiss()
                if (output == RenameGroupComponent.Output.NotPossible) noticeEvents.tryEmit(Notice.NotPossible)
            },
        )
        is DialogConfig.Remove -> Dialog.Remove(
            remove(context, group, PeerId(config.id), config.nickname, config.invited) { output ->
                dialogs.dismiss()
                if (output == RemoveMemberComponent.Output.NotPossible) noticeEvents.tryEmit(Notice.NotPossible)
            },
        )
        is DialogConfig.Block -> Dialog.Block(
            block(context, PeerId(config.id), config.nickname) { output ->
                dialogs.dismiss()
                if (output == BlockPeerComponent.Output.NotSaved) noticeEvents.tryEmit(Notice.NotSaved)
            },
        )
    }

    private data class Person(val id: Long, val nickname: String?, val items: List<Item>) {
        val name get() = PeerName(nickname, PeerId(id).code)
    }

    @Serializable
    private sealed interface DialogConfig {
        @Serializable
        data class Rename(val name: String) : DialogConfig

        @Serializable
        data class Remove(val id: Long, val nickname: String?, val invited: Boolean) : DialogConfig

        @Serializable
        data class Block(val id: Long, val nickname: String?) : DialogConfig
    }
}

@Inject
internal class DefaultGroupInfoComponentFactory(
    private val storeFactory: GroupInfoStoreFactory,
    private val menu: MemberMenuComponent.Factory,
    private val rename: RenameGroupComponent.Factory,
    private val remove: RemoveMemberComponent.Factory,
    private val block: BlockPeerComponent.Factory,
    private val invite: InviteComponent.Factory,
) : GroupInfoComponent.Factory {
    override fun invoke(componentContext: ComponentContext, group: ChatId, onOutput: (Output) -> Unit): GroupInfoComponent =
        DefaultGroupInfoComponent(componentContext, storeFactory, menu, rename, remove, block, invite, group, onOutput)
}
