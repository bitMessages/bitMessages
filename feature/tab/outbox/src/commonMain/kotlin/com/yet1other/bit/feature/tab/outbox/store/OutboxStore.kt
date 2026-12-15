package com.yet1other.bit.feature.tab.outbox.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.chat.DeliveryStatus

/**
 * Own messages the recipient has not confirmed yet (Queued, Sending or Sent, architecture §4.3), read from the chats until
 * the domain has `OutboxRepository.items` (02-interfaces): the private chats for name and reach, and each chat's
 * messages for the ones that wait.
 */
internal interface OutboxStore : Store<Nothing, OutboxStore.State, Nothing> {

    data class State(
        val chats: List<ChatSummary> = emptyList(),
        /** Per chat, its messages that wait, in the chat's display order. */
        val waiting: Map<ChatId, List<ChatMessage>> = emptyMap(),
    )

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class ChatsLoaded(val chats: List<ChatSummary>) : Msg
        data class WaitingLoaded(val waiting: Map<ChatId, List<ChatMessage>>) : Msg
    }
}

/**
 * Yours and not confirmed by the recipient. Only Delivered or Read ends the wait: a hop ack (Sent) never finishes an
 * Outbox entry (ADR-028), and Sent goes back to Queued after 30 s without a delivery ack (§4.3). Keeping Sending and
 * Sent means a card does not leave and come back on every try.
 */
internal fun ChatMessage.waitsInOutbox(): Boolean =
    mine && (status == DeliveryStatus.Queued || status == DeliveryStatus.Sending || status == DeliveryStatus.Sent)
