package com.yet1other.bit.feature.chat.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.ChatCapabilities
import com.yet1other.bit.domain.chat.ChatEntry
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.DeliveryStatus
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.MessageText
import com.yet1other.bit.domain.peer.PeerId

internal interface ChatStore : Store<ChatStore.Intent, ChatStore.State, ChatStore.Label> {

    sealed interface Intent {
        data class ChangeText(val text: String) : Intent
        data object Send : Intent

        /** Sends [Greeting] as a message, past the draft and the reply. Only while [State.canGreet]. */
        data object Greet : Intent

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
         * Removes [emoji] from your reactions on [key], or adds it after the others. When you already have as many as
         * the chat allows ([ChatCapabilities.reactionsPerPerson]) and it is not one of them, nothing changes and
         * [Label.ReactionLimitReached] says why.
         */
        data class ToggleReaction(val key: MessageKey, val emoji: String) : Intent

        /** Ends selection mode and deletes; the list drops them once committed (the messages flow). */
        data class Delete(val keys: List<MessageKey>, val forEveryone: Boolean) : Intent

        /**
         * The chat is on screen (resumed) or not. While it is, the peer's messages are marked read as they come;
         * when it goes, your typing stops.
         */
        data class Visible(val visible: Boolean) : Intent

        /** Sends the message [key] once more: one that nobody took ([ChatMessage.notSent]), or one that [failed]. */
        data class SendAgain(val key: MessageKey) : Intent

        /** Asks for the private chat with [peer]; [Label.OpenChat], or [Label.NoPrivateChat]. */
        data class MessagePrivately(val peer: PeerId) : Intent

        /**
         * Sends the recorder's finished [draft] as a voice note, replying to [State.replyTo]; from here the draft is the
         * store's to delete. [Label.VoiceSendRefused] when it is not stored.
         */
        data class SendVoice(val draft: String) : Intent

        /**
         * Plays the voice note [key], pauses it while it plays, or plays on from where it was paused. A note still
         * arriving plays the parts that are here and goes on with those that come meanwhile.
         */
        data class ToggleVoice(val key: MessageKey) : Intent

        /** Stops the note that plays (the recorder needs the player). */
        data object StopVoice : Intent

        /** Mutes or unmutes this chat; only a kind with [ChatCapabilities.canMute]. The header follows (the chat flow). */
        data class SetMuted(val on: Boolean) : Intent

        /**
         * Deletes every message of this chat on this phone, as Delete does without "for everyone": they stay on the
         * peer's phone, and your messages that have not gone yet are not sent. Only a kind that can delete the whole
         * chat and its messages ([ChatCapabilities.canDelete], [ChatCapabilities.canDeleteMessages]).
         */
        data object ClearHistory : Intent
    }

    data class State(
        val header: ChatHeader? = null,
        /** The lines of the chat, oldest first: messages, and in the Live area the notes between them. */
        val entries: List<ChatEntry> = emptyList(),
        /** [entries] are the chat's, not the empty start. */
        val loaded: Boolean = false,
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
        /** The voice note that plays or is paused; null when none. */
        val playback: Playback? = null,
        /** The voice notes of this chat played since the app started: no unplayed dot. */
        val played: Set<MessageKey> = emptySet(),
    ) {
        val messages: List<ChatMessage> by lazy(LazyThreadSafetyMode.NONE) { entries.filterIsInstance<ChatMessage>() }

        /** Null until the header is loaded: nothing that depends on the kind is done before. */
        val can: ChatCapabilities? get() = header?.kind?.capabilities

        /** Nobody is in the Live area: what you send is kept as not sent. */
        val nobodyNear: Boolean get() = header?.inArea == 0

        val canSend: Boolean
            get() = can.let { it != null && !committing && MessageText.normalize(text, it.maxTextBytes) != null }

        /** The chat has no line yet, and its kind greets. */
        val canGreet: Boolean get() = can?.hasGreeting == true && loaded && entries.isEmpty()
    }

    /** [positionMs] into the note [key]; [playing] false while paused. */
    data class Playback(val key: MessageKey, val positionMs: Long, val playing: Boolean)

    /** [current]: the match the list shows; null when nothing matches [query]. */
    data class Search(val query: String = "", val current: MessageKey? = null)

    /** One-off events for the component; not kept in [State], so they never come back after a restore. */
    sealed interface Label {
        /** The phone could not store a change (mute, a delete, a reaction); the chat still shows what is stored. */
        data object NotSaved : Label

        /** A new reaction was refused: you already have the most a person can put on one message. */
        data object ReactionLimitReached : Label

        /** The reactions were refused as not valid; nothing changed. */
        data object ReactionRefused : Label

        /** Delete for everyone was refused: not every message was yours. Nothing was deleted. */
        data object DeleteRefused : Label

        /** The text was not stored and not sent; it is still in the field. */
        data object SendRefused : Label

        /** The wave was not stored and not sent; it can be tapped again. */
        data object GreetingRefused : Label

        /** Send again found nobody either; the message stays as it is. */
        data object StillNobodyNear : Label

        /** A failed message could not go back to the Outbox; it is still failed. */
        data object NotQueuedAgain : Label

        /** A failed message is past the limit for Send again; it is still failed. */
        data object TooOldToSendAgain : Label

        data class OpenChat(val chat: ChatId) : Label

        /** Message privately: there is no chat to open. */
        data object NoPrivateChat : Label

        /** The recorded note did not encode or was not stored; the draft is gone. */
        data object VoiceSendRefused : Label

        /** Nothing of the note can be played yet: its first part has not arrived. */
        data object VoiceNotHereYet : Label

        /** The note arrived damaged ([com.yet1other.bit.domain.chat.VoiceState.Broken]) or this phone cannot play it. */
        data object VoiceNotPlayable : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class HeaderLoaded(val header: ChatHeader?) : Msg
        data class EntriesLoaded(val entries: List<ChatEntry>) : Msg
        data class TextChanged(val text: String) : Msg
        data class Committing(val on: Boolean) : Msg
        data class SelectionToggled(val key: MessageKey) : Msg
        data object SelectionCleared : Msg
        data class SearchChanged(val search: Search?) : Msg
        data class ReplyChanged(val key: MessageKey?) : Msg
        data class OriginalShown(val key: MessageKey) : Msg
        data class PlaybackChanged(val playback: Playback?) : Msg
        data class Played(val keys: Set<MessageKey>) : Msg
    }
}

/** Yours, and its Outbox time limit ended. It stays until you send it again or delete it. */
internal val ChatMessage.failed: Boolean get() = mine && status == DeliveryStatus.Failed

/** What the wave of an empty chat sends: an ordinary text message. */
internal const val Greeting: String = "\uD83D\uDC4B"
