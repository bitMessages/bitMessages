package com.yet1other.bit.feature.tab.settings.page.privacy.blocked

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.take
import kotlinx.datetime.LocalDate

/**
 * For Compose previews and UI tests: [count] people, Alex and Sam first; 0: "Nobody is blocked." Unblock takes one
 * away.
 */
class PreviewBlockedPeersComponent(count: Int = 2, private val onOutput: (BlockedPeersComponent.Output) -> Unit = {}) :
    BlockedPeersComponent {
    private val all =
        List(count) { index ->
            val name = listOf("Alex", "Sam", "Konstantin Alexandrovich", "Nino")[index % 4]
            BlockedPeersComponent.Item(
                peer = PeerId(index.toLong()),
                name = PeerName(name, (0x371C + index).toString(16).uppercase()),
                initial = name.take(1),
                avatar = Avatar.Shape(index = index % 8, color = index % 8),
                since = LocalDate(2026, 11, 10),
            )
        }
    private val state = MutableValue(BlockedPeersComponent.Model(all))
    override val model: Value<BlockedPeersComponent.Model> = state

    private val events = MutableSharedFlow<BlockedPeersComponent.Notice>(extraBufferCapacity = 1)
    override val notices: Flow<BlockedPeersComponent.Notice> = events

    override fun onUnblockClicked(peer: PeerId) {
        show { it.peer != peer && it in state.value.peers.orEmpty() }
        all.firstOrNull { it.peer == peer }
            ?.let { events.tryEmit(BlockedPeersComponent.Notice.Unblocked(peer, it.name)) }
    }

    override fun onUndoClicked(peer: PeerId) = show { it.peer == peer || it in state.value.peers.orEmpty() }

    override fun onBackClicked() = onOutput(BlockedPeersComponent.Output.Back)

    private fun show(which: (BlockedPeersComponent.Item) -> Boolean) {
        state.value = BlockedPeersComponent.Model(all.filter(which))
    }
}
