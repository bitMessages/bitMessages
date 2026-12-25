package com.yet1other.bit.feature.chat.panel.attach

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.panel.attach.AttachPanelComponent.Item
import com.yet1other.bit.feature.chat.panel.attach.AttachPanelComponent.Model

/** For Compose previews and UI tests. */
class PreviewAttachPanelComponent(
    items: List<Item> = Item.entries,
    private val onClosed: () -> Unit = {},
) : AttachPanelComponent {
    private val _model = MutableValue(Model(items))
    override val model: Value<Model> = _model

    override fun onItemsChanged(items: List<Item>) {
        _model.value = Model(items)
    }

    override fun onCloseClicked() = onClosed()
}
