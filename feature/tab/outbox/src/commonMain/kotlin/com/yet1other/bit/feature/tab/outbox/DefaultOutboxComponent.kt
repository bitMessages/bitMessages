package com.yet1other.bit.feature.tab.outbox

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.MessageKey
import dev.zacsweers.metro.Inject

/** No outbox in the domain until M4: the honest empty state. */
internal class DefaultOutboxComponent(
    componentContext: ComponentContext,
) : OutboxComponent, ComponentContext by componentContext {

    override val model: Value<OutboxComponent.Model> =
        MutableValue(OutboxComponent.Model(items = emptyList(), waiting = 0, failed = 0, actions = false))

    override fun onCancelClicked(key: MessageKey) = Unit

    override fun onRetryClicked(key: MessageKey) = Unit
}

@Inject
internal class DefaultOutboxComponentFactory : OutboxComponent.Factory {
    override fun invoke(componentContext: ComponentContext): OutboxComponent = DefaultOutboxComponent(componentContext)
}
