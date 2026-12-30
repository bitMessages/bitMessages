package com.yet1other.bit.feature.chat.panel.attach

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.panel.attach.AttachPanelComponent.Item
import com.yet1other.bit.feature.chat.panel.attach.AttachPanelComponent.Model
import dev.zacsweers.metro.Inject

internal class DefaultAttachPanelComponent(
    componentContext: ComponentContext,
    items: List<Item>,
    private val onClosed: () -> Unit,
) : AttachPanelComponent, ComponentContext by componentContext {

    private val _model = MutableValue(Model(items))
    override val model: Value<Model> = _model

    override fun onItemsChanged(items: List<Item>) {
        _model.value = Model(items)
    }

    override fun onCloseClicked() = onClosed()
}

@Inject
internal class DefaultAttachPanelComponentFactory : AttachPanelComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        items: List<Item>,
        onClosed: () -> Unit,
    ): AttachPanelComponent = DefaultAttachPanelComponent(componentContext, items, onClosed)
}
