package com.yet1other.bit.feature.chat.sheet.text

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value

/** For Compose previews and UI tests. */
class PreviewSelectTextComponent(
    text: String = "Battery at 40%. I stay near the tent.",
    private val onDismissedCallback: () -> Unit = {},
) : SelectTextComponent {
    override val model: Value<SelectTextComponent.Model> = MutableValue(SelectTextComponent.Model(text))

    override fun onDismissed() = onDismissedCallback()
}
