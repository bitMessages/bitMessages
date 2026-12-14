package com.yet1other.bit.feature.tab.outbox

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.feature.tab.outbox.mapper.toModel
import com.yet1other.bit.feature.tab.outbox.store.OutboxStoreFactory
import dev.zacsweers.metro.Inject

/**
 * Own messages that have not left this phone, from the chats. The domain has no Cancel or Retry yet, so the Model
 * hides the buttons ([OutboxComponent.Model.actions] false) and the two intents are never called from the UI.
 * M4: call the domain's cancel and retry here, and set `actions` in the mapper.
 */
internal class DefaultOutboxComponent(
    componentContext: ComponentContext,
    storeFactory: OutboxStoreFactory,
) : OutboxComponent, ComponentContext by componentContext {

    // Retained across configuration changes (instanceKeeper) and disposed with the component.
    private val store = instanceKeeper.getStore { storeFactory.create() }

    override val model: Value<OutboxComponent.Model> = store.asValue().map { it.toModel() }

    override fun onCancelClicked(key: MessageKey) = Unit

    override fun onRetryClicked(key: MessageKey) = Unit
}

@Inject
internal class DefaultOutboxComponentFactory(
    private val storeFactory: OutboxStoreFactory,
) : OutboxComponent.Factory {
    override fun invoke(componentContext: ComponentContext): OutboxComponent =
        DefaultOutboxComponent(componentContext, storeFactory)
}
