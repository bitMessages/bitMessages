package com.yet1other.bit.feature.live.menu.nickname

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.live.PeerKey
import com.yet1other.bit.feature.live.menu.nickname.NicknameMenuComponent.Action
import com.yet1other.bit.feature.live.menu.nickname.NicknameMenuComponent.Output

/** For Compose previews and UI tests. The default is the drawn frame: Alex #B71C. */
class PreviewNicknameMenuComponent(
    model: NicknameMenuComponent.Model = NicknameMenuComponent.Model(
        peer = PeerKey("alex-b71c"),
        nickname = "Alex",
        fingerprintSuffix = "#B71C",
        verified = false,
        actions = Action.entries,
    ),
    private val onOutput: (Output) -> Unit = {},
) : NicknameMenuComponent {
    override val model: Value<NicknameMenuComponent.Model> = MutableValue(model)

    override fun onActionClicked(action: Action) = onOutput(Output.Picked(model.value.peer, action))

    override fun onDismissed() = onOutput(Output.Dismissed)
}
