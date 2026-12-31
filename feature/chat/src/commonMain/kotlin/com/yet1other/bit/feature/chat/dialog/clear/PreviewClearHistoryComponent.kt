package com.yet1other.bit.feature.chat.dialog.clear

import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.dialog.clear.ClearHistoryComponent.Output

/** For Compose previews and UI tests. */
class PreviewClearHistoryComponent(
    override val peer: PeerName = PeerName("Sam", "7C41"),
    private val onOutput: (Output) -> Unit = {},
) : ClearHistoryComponent {

    override fun onClearClicked() = onOutput(Output.Cleared)

    override fun onCancelClicked() = onOutput(Output.Cancelled)
}
