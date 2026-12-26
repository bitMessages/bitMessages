package com.yet1other.bit.feature.tab.settings.page.privacy.dialog.blocked

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerName
import kotlinx.datetime.LocalDate

/** For Compose previews and UI tests: Alex, blocked 10 Nov, and Sam, unblocked just now. [empty]: "No blocked peers." */
class PreviewBlockedPeersComponent(empty: Boolean = false, private val onOutput: (BlockedPeersComponent.Output) -> Unit = {}) : BlockedPeersComponent {
    private val state = MutableValue(
        BlockedPeersComponent.Model(
            peers = if (empty) {
                emptyList()
            } else {
                listOf(
                    BlockedPeersComponent.Item(PeerId(1), PeerName("Alex", "371C"), "A", Avatar.Shape(index = 3, color = 3), Day),
                    BlockedPeersComponent.Item(PeerId(2), PeerName("Sam", "7C41"), "S", Avatar.Shape(index = 5, color = 5), since = null),
                )
            },
        ),
    )
    override val model: Value<BlockedPeersComponent.Model> = state

    override fun onUnblockClicked(peer: PeerId) = set(peer, since = null)

    override fun onUndoClicked(peer: PeerId) = set(peer, Day)

    override fun onDoneClicked() = onOutput(BlockedPeersComponent.Output.Done)

    private fun set(peer: PeerId, since: LocalDate?) {
        state.value = state.value.copy(peers = state.value.peers?.map { if (it.peer == peer) it.copy(since = since) else it })
    }

    private companion object {
        val Day = LocalDate(2026, 11, 10)
    }
}
