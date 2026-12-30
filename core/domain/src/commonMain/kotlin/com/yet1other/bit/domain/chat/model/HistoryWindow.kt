package com.yet1other.bit.domain.chat.model

/**
 * Part of a chat, oldest first, without holes.
 *
 * [at]: the entry the last move was for, null for the end of the chat; the list goes there when [move] changed, and
 * stays where it is when only the rest did. [hasOlder], [hasNewer]: the chat goes on past the window; the button down
 * needs [hasNewer]. [unread]: what was unread when the chat opened, never changed after: the line "N new messages"
 * stands before it. Null: nothing was. [unreadNow]: how many messages of the peer in the whole chat are unread now, in
 * the window or not; 0 in Saved messages and the Live area.
 */
data class HistoryWindow(
    val entries: List<ChatEntry>,
    val at: MessageKey?,
    val move: Int,
    val hasOlder: Boolean,
    val hasNewer: Boolean,
    val unread: Unread?,
    val unreadNow: Int,
) {
    /** [first]: the first unread message in display order. [count]: how many there were. */
    data class Unread(val first: MessageKey, val count: Int)
}
