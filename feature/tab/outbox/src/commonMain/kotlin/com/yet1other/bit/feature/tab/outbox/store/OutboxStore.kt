package com.yet1other.bit.feature.tab.outbox.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.outbox.OutboxItem
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import kotlin.time.Instant

/** Own messages the recipient has not confirmed yet, and the names of the people they go to. */
internal interface OutboxStore : Store<OutboxStore.Intent, OutboxStore.State, OutboxStore.Label> {

    sealed interface Intent {
        /** Cancel while it waits, Delete once it failed: removed here and, when it is there, from the peer's phone. */
        data class Cancel(val key: MessageKey) : Intent

        /** Retry now while it waits, Send again once it failed. */
        data class SendAgain(val key: MessageKey) : Intent

        /** The tab is on screen again: the time left may have changed meanwhile. */
        data object CheckTime : Intent
    }

    data class State(
        val items: List<OutboxItem> = emptyList(),
        val peers: Map<PeerId, Peer> = emptyMap(),
        /** When the time left was last looked at. */
        val now: Instant,
    )

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class ItemsLoaded(val items: List<OutboxItem>, val now: Instant) : Msg

        data class PeersLoaded(val peers: Map<PeerId, Peer>) : Msg

        data class TimeChanged(val now: Instant) : Msg
    }

    sealed interface Label {
        /** Still in the Outbox, as it was. */
        data object NotCancelled : Label

        data object NotSentAgain : Label

        /** Past the limit for Send again; still failed. */
        data object TooOldToSendAgain : Label
    }
}
