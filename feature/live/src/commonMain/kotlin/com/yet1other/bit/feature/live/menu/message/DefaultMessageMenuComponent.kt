package com.yet1other.bit.feature.live.menu.message

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.live.menu.message.MessageMenuComponent.Action
import com.yet1other.bit.feature.live.menu.message.MessageMenuComponent.Output
import dev.zacsweers.metro.Inject

/** Shows the snapshot it was opened with; a pick outside [MessageMenuComponent.Model.actions] does nothing. */
internal class DefaultMessageMenuComponent(
    componentContext: ComponentContext,
    model: MessageMenuComponent.Model,
    private val onOutput: (Output) -> Unit,
) : MessageMenuComponent, ComponentContext by componentContext {

    override val model: Value<MessageMenuComponent.Model> = MutableValue(model)

    override fun onActionClicked(action: Action) {
        val model = model.value
        if (action in model.actions) onOutput(Output.Picked(model.message, model.peer, action))
    }

    override fun onDismissed() = onOutput(Output.Dismissed)
}

@Inject
internal class DefaultMessageMenuComponentFactory : MessageMenuComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        model: MessageMenuComponent.Model,
        onOutput: (Output) -> Unit,
    ): MessageMenuComponent = DefaultMessageMenuComponent(componentContext, model, onOutput)
}
