package com.yet1other.bit.feature.chat.menu.attach

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value

/** For Compose previews and UI tests. */
class PreviewAttachMenuComponent(
    items: AttachMenuComponent.Model = AttachMenuComponent.Model(camera = true, paste = true),
    private val dismiss: () -> Unit = {},
) : AttachMenuComponent {
    override val model: Value<AttachMenuComponent.Model> = MutableValue(items)

    override fun onDismissed() = dismiss()
}
