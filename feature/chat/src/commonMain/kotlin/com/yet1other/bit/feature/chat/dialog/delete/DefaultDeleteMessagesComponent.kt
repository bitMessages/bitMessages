package com.yet1other.bit.feature.chat.dialog.delete

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.update
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.dialog.delete.DeleteMessagesComponent.Output
import dev.zacsweers.metro.Inject

/**
 * The option starts unticked: deleting on this phone is the safe default. The chat does the delete on [Output.Deleted].
 */
internal class DefaultDeleteMessagesComponent(
    componentContext: ComponentContext,
    count: Int,
    peer: PeerName?,
    inGroup: Boolean,
    forEveryoneOffered: Boolean,
    private val onOutput: (Output) -> Unit,
) : DeleteMessagesComponent, ComponentContext by componentContext {

    private val state = MutableValue(DeleteMessagesComponent.Model(count, peer, inGroup, forEveryoneOffered))

    override val model: Value<DeleteMessagesComponent.Model> = state

    override fun onForEveryoneToggled() {
        if (state.value.forEveryoneOffered) state.update { it.copy(forEveryone = !it.forEveryone) }
    }

    override fun onDeleteClicked() = onOutput(Output.Deleted(state.value.forEveryone))

    override fun onCancelClicked() = onOutput(Output.Cancelled)
}

@Inject
internal class DefaultDeleteMessagesComponentFactory : DeleteMessagesComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        count: Int,
        peer: PeerName?,
        inGroup: Boolean,
        forEveryoneOffered: Boolean,
        onOutput: (Output) -> Unit,
    ): DeleteMessagesComponent =
        DefaultDeleteMessagesComponent(componentContext, count, peer, inGroup, forEveryoneOffered, onOutput)
}
