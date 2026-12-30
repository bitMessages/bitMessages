package com.yet1other.bit.feature.groups.invitation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.subscribe
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.combine
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.groups.invitation.InvitationComponent.Output
import com.yet1other.bit.feature.groups.invitation.mapper.toModel
import com.yet1other.bit.feature.groups.invitation.store.InvitationStore
import com.yet1other.bit.feature.groups.invitation.store.InvitationStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

internal class DefaultInvitationComponent(
    componentContext: ComponentContext,
    storeFactory: InvitationStoreFactory,
    private val block: BlockPeerComponent.Factory,
    chat: ChatId,
    private val onOutput: (Output) -> Unit,
) : InvitationComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create(chat) }

    /** A block ends the invitation, and that is not "taken back". */
    private val blocking = MutableValue(false)

    override val model: Value<InvitationComponent.Model> =
        combine(store.asValue(), blocking) { state, blocking ->
            state.toModel().let { if (blocking) it.copy(gone = false, answering = true) else it }
        }

    private val notices =
        MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val notSaved: Flow<Unit> = notices

    /** The sheet went down while the answer was being stored: then its end is said by [onOutput]. */
    private var closed = false

    private val dialogs = SlotNavigation<BlockConfig>()

    override val dialogSlot: Value<ChildSlot<*, BlockPeerComponent>> =
        childSlot(source = dialogs, serializer = BlockConfig.serializer(), key = "dialog", handleBackButton = false) {
            config,
            context ->
            blocking.value = true
            block(context, PeerId(config.id), config.nickname) { output ->
                dialogs.dismiss()
                if (output != BlockPeerComponent.Output.Blocked) blocking.value = false
                when (output) {
                    BlockPeerComponent.Output.Blocked -> onOutput(Output.Closed)
                    BlockPeerComponent.Output.NotSaved -> notices.tryEmit(Unit)
                    BlockPeerComponent.Output.Cancelled -> Unit
                }
            }
        }

    init {
        store.asValue().subscribe(lifecycle) { if (closed && it.gone) onOutput(Output.Closed) }
        coroutineScope().launch {
            store.labels.collect { label ->
                when (label) {
                    InvitationStore.Label.Joined -> onOutput(Output.Joined)
                    InvitationStore.Label.Declined -> onOutput(Output.Closed)
                    InvitationStore.Label.NotSaved -> if (closed) onOutput(Output.NotSaved) else notices.emit(Unit)
                }
            }
        }
    }

    override fun onJoinClicked() = store.accept(InvitationStore.Intent.Join)

    override fun onDeclineClicked() = store.accept(InvitationStore.Intent.Decline)

    override fun onBlockClicked() {
        val model = model.value
        val inviter = model.inviter ?: return
        if (!model.answering && !model.gone) dialogs.activate(BlockConfig(inviter.id.value, inviter.name.nickname))
    }

    override fun onCloseClicked() {
        if (store.state.answering) closed = true else onOutput(Output.Closed)
    }

    @Serializable private data class BlockConfig(val id: Long, val nickname: String?)
}

@Inject
internal class DefaultInvitationComponentFactory(
    private val storeFactory: InvitationStoreFactory,
    private val block: BlockPeerComponent.Factory,
) : InvitationComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        chat: ChatId,
        onOutput: (Output) -> Unit,
    ): InvitationComponent = DefaultInvitationComponent(componentContext, storeFactory, block, chat, onOutput)
}
