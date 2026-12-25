package com.yet1other.bit.feature.chat.menu.attach

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import dev.zacsweers.metro.Inject

internal class DefaultAttachMenuComponent(
    componentContext: ComponentContext,
    items: AttachMenuComponent.Model,
    private val dismiss: () -> Unit,
) : AttachMenuComponent, ComponentContext by componentContext {

    override val model: Value<AttachMenuComponent.Model> = MutableValue(items)

    override fun onDismissed() = dismiss()
}

@Inject
internal class DefaultAttachMenuComponentFactory : AttachMenuComponent.Factory {
    override fun invoke(componentContext: ComponentContext, items: AttachMenuComponent.Model, onDismissed: () -> Unit): AttachMenuComponent =
        DefaultAttachMenuComponent(componentContext, items, onDismissed)
}
