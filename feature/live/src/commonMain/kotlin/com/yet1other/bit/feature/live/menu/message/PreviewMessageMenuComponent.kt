package com.yet1other.bit.feature.live.menu.message

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.live.PeerKey
import com.yet1other.bit.feature.live.menu.message.MessageMenuComponent.Action
import com.yet1other.bit.feature.live.menu.message.MessageMenuComponent.Output

/** For Compose previews and UI tests. The default is the drawn frame: Alex #B71C's power bank message. */
class PreviewMessageMenuComponent(
    model: MessageMenuComponent.Model = MessageMenuComponent.Model(
        message = MessageKey("l5"),
        peer = PeerKey("alex-b71c"),
        from = "Alex",
        fingerprintSuffix = "#B71C",
        text = "Does anyone have a spare power bank?",
        time = "14:12",
        actions = Action.entries,
    ),
    private val onOutput: (Output) -> Unit = {},
) : MessageMenuComponent {
    override val model: Value<MessageMenuComponent.Model> = MutableValue(model)

    override fun onActionClicked(action: Action) =
        onOutput(Output.Picked(model.value.message, model.value.peer, action))

    override fun onDismissed() = onOutput(Output.Dismissed)
}
