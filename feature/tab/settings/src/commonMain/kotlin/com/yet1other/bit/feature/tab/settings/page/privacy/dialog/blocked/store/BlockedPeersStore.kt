package com.yet1other.bit.feature.tab.settings.page.privacy.dialog.blocked.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.peer.BlockedPeer
import com.yet1other.bit.domain.peer.PeerId

internal interface BlockedPeersStore : Store<BlockedPeersStore.Intent, BlockedPeersStore.State, BlockedPeersStore.Label> {

    sealed interface Intent {
        data class Unblock(val peer: PeerId) : Intent
        data class BlockAgain(val peer: PeerId) : Intent
    }

    /** Null until they are loaded. */
    data class State(val rows: List<Row>? = null)

    /** [blocked] false: unblocked while the dialog is open. */
    data class Row(val peer: BlockedPeer, val blocked: Boolean)

    sealed interface Label {
        data object NotSaved : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class Loaded(val blocked: List<BlockedPeer>) : Msg
    }
}
