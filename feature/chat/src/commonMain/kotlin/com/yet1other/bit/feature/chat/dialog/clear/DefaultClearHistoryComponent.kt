package com.yet1other.bit.feature.chat.dialog.clear

import com.arkivanov.decompose.ComponentContext
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.dialog.clear.ClearHistoryComponent.Output
import dev.zacsweers.metro.Inject

internal class DefaultClearHistoryComponent(
    componentContext: ComponentContext,
    override val peer: PeerName,
    private val onOutput: (Output) -> Unit,
) : ClearHistoryComponent, ComponentContext by componentContext {

    override fun onClearClicked() = onOutput(Output.Cleared)

    override fun onCancelClicked() = onOutput(Output.Cancelled)
}

@Inject
internal class DefaultClearHistoryComponentFactory : ClearHistoryComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        peer: PeerName,
        onOutput: (Output) -> Unit,
    ): ClearHistoryComponent = DefaultClearHistoryComponent(componentContext, peer, onOutput)
}
