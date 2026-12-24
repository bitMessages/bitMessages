package com.yet1other.bit.feature.chat.sheet.text

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import dev.zacsweers.metro.Inject

internal class DefaultSelectTextComponent(
    componentContext: ComponentContext,
    text: String,
    private val onDismissedCallback: () -> Unit,
) : SelectTextComponent, ComponentContext by componentContext {

    override val model: Value<SelectTextComponent.Model> = MutableValue(SelectTextComponent.Model(text))

    override fun onDismissed() = onDismissedCallback()
}

@Inject
internal class DefaultSelectTextComponentFactory : SelectTextComponent.Factory {
    override fun invoke(componentContext: ComponentContext, text: String, onDismissed: () -> Unit): SelectTextComponent =
        DefaultSelectTextComponent(componentContext, text, onDismissed)
}
