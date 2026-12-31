package com.yet1other.bit.feature.tab.outbox

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.operator.map
import com.arkivanov.essenty.lifecycle.doOnResume
import com.arkivanov.mvikotlin.core.instancekeeper.getStore
import com.arkivanov.mvikotlin.extensions.coroutines.labels
import com.yet1other.bit.common.decompose.asValue
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.tab.outbox.OutboxComponent.Notice
import com.yet1other.bit.feature.tab.outbox.mapper.toModel
import com.yet1other.bit.feature.tab.outbox.store.OutboxStore
import com.yet1other.bit.feature.tab.outbox.store.OutboxStoreFactory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Own messages the recipient has not confirmed, from the domain's Outbox. */
internal class DefaultOutboxComponent(
    componentContext: ComponentContext,
    storeFactory: OutboxStoreFactory,
) : OutboxComponent, ComponentContext by componentContext {

    // Retained across configuration changes (instanceKeeper) and disposed with the component.
    private val store = instanceKeeper.getStore { storeFactory.create() }

    override val model: Value<OutboxComponent.Model> = store.asValue().map { it.toModel() }

    override val notices: Flow<Notice> =
        store.labels.map { label ->
            when (label) {
                OutboxStore.Label.NotCancelled -> Notice.NotDeleted
                OutboxStore.Label.NotSentAgain -> Notice.NotSentAgain
                OutboxStore.Label.TooOldToSendAgain -> Notice.TooOldToSendAgain
            }
        }

    init {
        lifecycle.doOnResume { store.accept(OutboxStore.Intent.CheckTime) }
    }

    override fun onCancelClicked(key: MessageKey) = store.accept(OutboxStore.Intent.Cancel(key))

    override fun onRetryClicked(key: MessageKey) = store.accept(OutboxStore.Intent.SendAgain(key))
}

@Inject
internal class DefaultOutboxComponentFactory(
    private val storeFactory: OutboxStoreFactory,
) : OutboxComponent.Factory {
    override fun invoke(componentContext: ComponentContext): OutboxComponent =
        DefaultOutboxComponent(componentContext, storeFactory)
}
