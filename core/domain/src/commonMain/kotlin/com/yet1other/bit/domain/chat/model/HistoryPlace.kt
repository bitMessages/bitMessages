package com.yet1other.bit.domain.chat.model

import kotlin.time.Instant

/** Where a chat opens or goes to. */
sealed interface HistoryPlace {
    /** The end of the chat. */
    data object Newest : HistoryPlace

    /** The first message of the peer that is not read yet; [Newest] when there is none, and always in the Live area. */
    data object FirstUnread : HistoryPlace

    data class Message(val key: MessageKey) : HistoryPlace

    /** The first entry at or after [at] (a day picked in the calendar); [Newest] when there is none. */
    data class Time(val at: Instant) : HistoryPlace
}
