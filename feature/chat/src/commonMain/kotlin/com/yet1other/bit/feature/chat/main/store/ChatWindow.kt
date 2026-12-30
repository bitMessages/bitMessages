package com.yet1other.bit.feature.chat.main.store

import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.HistoryWindow
import com.yet1other.bit.domain.chat.model.MessageKey

/**
 * The state with the next [window] of the chat. What it shows changes; what the user picked stays, in the window or
 * not.
 */
internal fun ChatStore.State.with(window: HistoryWindow, offset: Int? = null): ChatStore.State {
    val next =
        copy(
            entries = window.entries,
            loaded = true,
            hasOlder = window.hasOlder,
            hasNewer = window.hasNewer,
            move = window.move,
            place = placeIn(window, offset),
            line = lineIn(window),
            unread = window.unreadNow,
        )
    val missing = next.missing
    return if (missing.isEmpty()) next.copy(kept = emptyList())
    else {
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
        editing = editing?.takeIf { it.key !in gone },
    )
}

/**
 * The messages out of the window that the chat still needs: selected, replied to, edited, playing, and the original of
 * a quote without a text (what it is, a voice note or something newer, is known from the original only).
 */
internal val ChatStore.State.missing: Set<MessageKey>
    get() {
        val here = messages.mapTo(HashSet()) { it.key }
        val needed = LinkedHashSet(selection)
        replyTo?.let(needed::add)
        editing?.let { needed += it.key }
        playback?.let { needed += it.key }
        messages.forEach { message ->
            message.replyTo
                ?.takeIf { it.text?.isEmpty() == true && !it.photo && it.file == null }
                ?.let { needed += it.key }
        }
        return needed.filterTo(LinkedHashSet()) { it !in here }
    }

/**
 * A place that the list has not gone to yet stays until it did. When its message is deleted meanwhile, it is the
 * message after it, as for the line; with none left it stays as it is, and is [lost].
 */
private fun ChatStore.State.placeIn(window: HistoryWindow, offset: Int?): ChatStore.Place? {
    if (window.move != move) return ChatStore.Place(window.move, window.at, offset.takeIf { window.at != null })
    val at = place?.at ?: return place
    val here = window.entries.mapTo(HashSet()) { it.key }
    val was = entries.indexOfFirst { it.key == at }
    if (at in here || was < 0) return place
    val next = entries.subList(was + 1, entries.size).firstOrNull { it.key in here } ?: return place
    return place.copy(at = next.key, offset = place.offset?.let { 0 })
}

/** The message of the place is gone: the list cannot go there, wherever it stands it is not in its place. */
internal val ChatStore.State.lost: Boolean
    get() = place?.at?.let { at -> entries.none { it.key == at } } == true

/**
 * The line stands before the first unread message for as long as the chat is open. When that message is deleted it
 * stands before the next one; when it is only out of the window the line waits for it there.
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
