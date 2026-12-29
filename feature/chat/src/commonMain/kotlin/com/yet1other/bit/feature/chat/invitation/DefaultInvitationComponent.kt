package com.yet1other.bit.feature.chat.invitation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.chat.invitation.InvitationComponent.Output
import com.yet1other.bit.feature.chat.invitation.mapper.toModel
import com.yet1other.bit.feature.chat.invitation.store.InvitationStore
import com.yet1other.bit.feature.chat.invitation.store.InvitationStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal class DefaultInvitationComponent(
    componentContext: ComponentContext,
    storeFactory: InvitationStoreFactory,
    chat: ChatId,
    private val onOutput: (Output) -> Unit,
) : InvitationComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create(chat) }

    override val model: Value<InvitationComponent.Model> = store.asValue().map { it.toModel(chat) }

    override val notSaved: Flow<Unit> = store.labels.filter { it == InvitationStore.Label.NotSaved }.map { }

    init {
        coroutineScope().launch { store.labels.collect { if (it == InvitationStore.Label.Declined) onOutput(Output.Closed) } }
    }

    override fun onJoinClicked() = store.accept(InvitationStore.Intent.Join)

    override fun onDeclineClicked() = store.accept(InvitationStore.Intent.Decline)

    override fun onBlockClicked() {
        val model = model.value
        if (!model.answering && !model.gone) model.inviter?.let { onOutput(Output.Block(it)) }
    }

    override fun onCloseClicked() = onOutput(Output.Closed)
}

@Inject
internal class DefaultInvitationComponentFactory(private val storeFactory: InvitationStoreFactory) : InvitationComponent.Factory {
    override fun invoke(componentContext: ComponentContext, chat: ChatId, onOutput: (Output) -> Unit): InvitationComponent =
        DefaultInvitationComponent(componentContext, storeFactory, chat, onOutput)
}
