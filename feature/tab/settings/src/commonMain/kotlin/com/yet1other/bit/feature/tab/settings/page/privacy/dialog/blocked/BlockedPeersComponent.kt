package com.yet1other.bit.feature.tab.settings.page.privacy.dialog.blocked

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerName
import kotlinx.datetime.LocalDate

/**
 * The Blocked peers dialog (ADR-060): "Blocked peers cannot send you messages.", each peer with the day of the block and Unblock,
 * "No blocked peers." when empty, and Done. Somebody unblocked here keeps the row, with Undo, until the dialog closes.
 */
interface BlockedPeersComponent {
    /** The newest block first. */
    val model: Value<Model>

    fun onUnblockClicked(peer: PeerId)

    /** Blocks them again. */
    fun onUndoClicked(peer: PeerId)

    fun onDoneClicked()

    /** [peers] is null until they are loaded. */
    data class Model(val peers: List<Item>?)

    data class Item(
        val peer: PeerId,
        val name: PeerName,
        val initial: String,
        val avatar: Avatar,
        /** "Blocked 25 Dec"; null: unblocked just now, with Undo. */
        val since: LocalDate?,
    )

    sealed interface Output {
        data object Done : Output

        /** The change could not be stored. */
        data object NotSaved : Output
    }

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, onOutput: (Output) -> Unit): BlockedPeersComponent
    }
}
