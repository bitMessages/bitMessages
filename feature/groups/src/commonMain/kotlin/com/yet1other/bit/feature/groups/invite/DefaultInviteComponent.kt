package com.yet1other.bit.feature.groups.invite

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.feature.groups.invite.InviteComponent.Notice
import com.yet1other.bit.feature.groups.invite.InviteComponent.Output
import com.yet1other.bit.feature.groups.invite.mapper.toModel
import com.yet1other.bit.feature.groups.invite.store.InviteStore
import com.yet1other.bit.feature.groups.invite.store.InviteStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch

internal class DefaultInviteComponent(
    componentContext: ComponentContext,
    storeFactory: InviteStoreFactory,
    group: ChatId?,
    private val onOutput: (Output) -> Unit,
) : InviteComponent, ComponentContext by componentContext {

    private val store = instanceKeeper.getStore { storeFactory.create(group, stateKeeper.consume(KEY, InviteStore.Saved.serializer())) }

    override val model: Value<InviteComponent.Model> = store.asValue().map { it.toModel() }

    override val notices: Flow<Notice> = store.labels.mapNotNull { label ->
        when (label) {
            InviteStore.Label.NotSaved -> Notice.NotSaved
            InviteStore.Label.NotPossible -> Notice.NotPossible
            is InviteStore.Label.Done -> null
        }
    }

    init {
        stateKeeper.register(KEY, InviteStore.Saved.serializer()) { InviteStore.Saved(store.state.name, store.state.selected) }
        coroutineScope().launch { store.labels.collect { if (it is InviteStore.Label.Done) onOutput(Output.Done(it.chat)) } }
    }

    override fun onNameChanged(text: String) = store.accept(InviteStore.Intent.ChangeName(text))

    override fun onQueryChanged(query: String) = store.accept(InviteStore.Intent.ChangeQuery(query))

    override fun onPersonClicked(id: PeerId) = store.accept(InviteStore.Intent.Toggle(id))

    override fun onDoneClicked() = store.accept(InviteStore.Intent.Finish)

    override fun onCloseClicked() = onOutput(Output.Closed)

    private companion object {
        const val KEY = "invite"
    }
}

@Inject
internal class DefaultInviteComponentFactory(private val storeFactory: InviteStoreFactory) : InviteComponent.Factory {
    override fun invoke(componentContext: ComponentContext, group: ChatId?, onOutput: (Output) -> Unit): InviteComponent =
        DefaultInviteComponent(componentContext, storeFactory, group, onOutput)
}
