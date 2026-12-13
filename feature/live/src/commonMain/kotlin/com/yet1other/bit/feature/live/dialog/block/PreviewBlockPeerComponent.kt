package com.yet1other.bit.feature.live.dialog.block

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.live.PeerKey
import com.yet1other.bit.feature.live.dialog.block.BlockPeerComponent.Output

/** For Compose previews and UI tests. */
class PreviewBlockPeerComponent(
    private val peer: PeerKey = PeerKey("alex-b71c"),
    nickname: String = "Alex",
    fingerprintSuffix: String? = "#B71C",
    private val onOutput: (Output) -> Unit = {},
) : BlockPeerComponent {
    override val model: Value<BlockPeerComponent.Model> =
        MutableValue(BlockPeerComponent.Model(nickname, fingerprintSuffix))

    override fun onBlockClicked() = onOutput(Output.Confirmed(peer))

    override fun onCancelClicked() = onOutput(Output.Cancelled)
}
