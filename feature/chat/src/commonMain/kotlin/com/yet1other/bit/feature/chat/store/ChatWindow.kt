package com.yet1other.bit.feature.chat.store

import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.HistoryWindow
import com.yet1other.bit.domain.chat.MessageKey

/** The state with the next [window] of the chat. What it shows changes; what the user picked stays, in the window or not. */
internal fun ChatStore.State.with(window: HistoryWindow): ChatStore.State {
    val next = copy(
        entries = window.entries,
        loaded = true,
        hasOlder = window.hasOlder,
        hasNewer = window.hasNewer,
        move = window.move,
        // A place that the list has not gone to yet stays until it did.
        place = if (window.move != move) ChatStore.Place(window.move, window.at) else place,
        line = lineIn(window),
    )
    val missing = next.missing
    return if (missing.isEmpty()) next.copy(kept = emptyList()) else {
        next.copy(kept = (messages + kept).filter { it.key in missing }.distinctBy { it.key })
    }
}

/** [found]: those of [asked] that this phone still has. The others are gone, and so is what was picked of them. */
internal fun ChatStore.State.withKept(asked: Set<MessageKey>, found: List<ChatMessage>): ChatStore.State {
    val gone = asked - found.mapTo(HashSet()) { it.key } - messages.mapTo(HashSet()) { it.key }
    return copy(
        kept = found.filter { it.key in missing },
        selection = selection - gone,
        // A reply to a message that is gone (deleted) is no reply.
        replyTo = replyTo?.takeIf { it !in gone },
    )
}

/**
 * The messages out of the window that the chat still needs: selected, replied to, playing, and the original of a quote without a
 * text (what it is, a voice note or something newer, is known from the original only).
 */
internal val ChatStore.State.missing: Set<MessageKey>
    get() {
        val here = messages.mapTo(HashSet()) { it.key }
        val needed = LinkedHashSet(selection)
        replyTo?.let(needed::add)
        playback?.let { needed += it.key }
        messages.forEach { message -> message.replyTo?.takeIf { it.text?.isEmpty() == true }?.let { needed += it.key } }
        return needed.filterTo(LinkedHashSet()) { it !in here }
    }

/**
 * The line stands before the first unread message for as long as the chat is open. When that message is deleted it stands before the
 * next one; when it is only out of the window the line waits for it there.
 */
private fun ChatStore.State.lineIn(window: HistoryWindow): ChatStore.Line? {
    val now = line ?: return window.unread?.let { ChatStore.Line(it.first, it.count) }
    val here = window.entries.mapTo(HashSet()) { it.key }
    val was = entries.indexOfFirst { it.key == now.before }
    if (now.before in here || was < 0) return now
    val deleted = !window.hasOlder || entries.subList(0, was).any { it.key in here }
    val next = entries.subList(was + 1, entries.size).firstOrNull { it.key in here }
    return if (deleted && next != null) now.copy(before = next.key) else now
}
