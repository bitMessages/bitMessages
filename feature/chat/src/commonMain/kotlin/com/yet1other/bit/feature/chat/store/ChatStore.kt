package com.yet1other.bit.feature.chat.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.MessageKey

internal interface ChatStore : Store<ChatStore.Intent, ChatStore.State, ChatStore.Label> {

    sealed interface Intent {
        data class ChangeText(val text: String) : Intent
        data object Send : Intent

        /** Adds [key] to the selection or removes it; starts selection mode when it was empty. */
        data class ToggleSelection(val key: MessageKey) : Intent

        /** Ends selection mode. */
        data object ClearSelection : Intent

        /** Opens the search in this chat with an empty query; ends selection mode. */
        data object OpenSearch : Intent

        /** The newest message that holds [query] becomes the current match. */
        data class ChangeQuery(val query: String) : Intent

        /** The match before the current one (up in the list). */
        data object SearchOlder : Intent

        /** The match after the current one (down in the list). */
        data object SearchNewer : Intent

        data object CloseSearch : Intent

        /** The next message replies to [key] (swipe or Reply in the message menu). Only a message of this chat. */
        data class StartReply(val key: MessageKey) : Intent

        data object CancelReply : Intent

        /** A tap on a quote: its original is highlighted, if this chat has it. */
        data class ShowOriginal(val key: MessageKey) : Intent

        /**
         * Removes [emoji] from your reactions on [key], or adds it after the others. When you already have
         * [com.yet1other.bit.domain.chat.MessageReactions.MAX_PER_PERSON] and it is not one of them, nothing changes
         * and [Label.ReactionLimitReached] says why.
         */
        data class ToggleReaction(val key: MessageKey, val emoji: String) : Intent

        /** Ends selection mode and deletes; the list drops them once committed (the messages flow). */
        data class Delete(val keys: List<MessageKey>, val forEveryone: Boolean) : Intent

        /**
         * The chat is on screen (resumed) or not. While it is, the peer's messages are marked read as they come;
         * when it goes, your typing stops.
         */
        data class Visible(val visible: Boolean) : Intent
    }

    data class State(
        val header: ChatHeader? = null,
        val messages: List<ChatMessage> = emptyList(),
        val text: String = "",
        /** A send waits for its commit; the draft stays until then (architecture §8.3). */
        val committing: Boolean = false,
        /** Selection mode while not empty. Only keys of [messages]. */
        val selection: Set<MessageKey> = emptySet(),
        /** Searching in this chat; null when the search is closed. */
        val search: Search? = null,
        /** The message the draft replies to; null when it is not a reply. */
        val replyTo: MessageKey? = null,
        /** The original of the last tapped quote. */
        val original: MessageKey? = null,
    )

    /** [current]: the match the list shows; null when nothing matches [query]. */
    data class Search(val query: String = "", val current: MessageKey? = null)

    /** One-off events for the component; not kept in [State], so they never come back after a restore. */
    sealed interface Label {
        /** A new reaction was refused: you already have the most a person can put on one message. */
        data object ReactionLimitReached : Label

        /** The reactions were refused as not valid; nothing changed. */
        data object ReactionRefused : Label

        /** Delete for everyone was refused: not every message was yours. Nothing was deleted. */
        data object DeleteRefused : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class HeaderLoaded(val header: ChatHeader?) : Msg
        data class MessagesLoaded(val messages: List<ChatMessage>) : Msg
        data class TextChanged(val text: String) : Msg
        data class Committing(val on: Boolean) : Msg
        data class SelectionToggled(val key: MessageKey) : Msg
        data object SelectionCleared : Msg
        data class SearchChanged(val search: Search?) : Msg
        data class ReplyChanged(val key: MessageKey?) : Msg
        data class OriginalShown(val key: MessageKey) : Msg
    }
}
