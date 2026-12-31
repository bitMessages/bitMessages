package com.yet1other.bit.feature.chat.main.store

import com.yet1other.bit.domain.chat.model.ChatEntry
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.PhotoState
import com.yet1other.bit.domain.photo.PhotoLimits

/**
 * The entries as the list shows them: one in a row, or the photos of an album together (ADR-049 §2). A peer that puts
 * more photos into an album than it can hold gets another row for them. A row goes by the photo that came first; see
 * [inOrder].
 */
internal fun List<ChatEntry>.inRows(): List<List<ChatEntry>> {
    val rows = ArrayList<MutableList<ChatEntry>>(size)
    for (entry in this) {
        val row = rows.lastOrNull()
        if (row != null && row.size < PhotoLimits.MAX_ALBUM && sameAlbum(row.last(), entry)) row += entry
        else rows += mutableListOf(entry)
    }
    return rows
}

/**
 * The messages of one row in the order they were chosen, which is not always the one they arrived in: wherever an album
 * is shown or sent on.
 */
internal fun List<ChatMessage>.inOrder(): List<ChatMessage> =
    if (size == 1) this else sortedBy { it.photo?.album?.index ?: 0 }

private fun sameAlbum(one: ChatEntry, next: ChatEntry): Boolean {
    if (one !is ChatMessage || next !is ChatMessage) return false
    val album = one.photo?.album?.id ?: return false
    return next.photo?.album?.id == album &&
        next.mine == one.mine &&
        next.author?.id == one.author?.id &&
        next.forwardedFrom == one.forwardedFrom
}

/**
 * The message [key] with the rest of its album, in [inOrder]: whatever is done to one photo in the list is done to all
 * of them. Empty when it is gone.
 */
internal fun ChatStore.State.album(key: MessageKey): List<ChatMessage> =
    rows.firstOrNull { row -> row.any { it.key == key } }?.filterIsInstance<ChatMessage>()?.inOrder()
        ?: listOfNotNull(message(key))

/**
 * An album is as far as the last of its photos: the one whose status stands on its bubble. Null when none has a status,
 * as in a peer's.
 */
internal fun List<ChatMessage>.leastFar(): ChatMessage? = filter {
    it.status != null
}
    .minByOrNull { LEAST_FIRST.indexOf(it.status) }

private val LEAST_FIRST =
    listOf(
        DeliveryStatus.Failed,
        DeliveryStatus.Queued,
        DeliveryStatus.Sending,
        DeliveryStatus.Sent,
        DeliveryStatus.Delivered,
        DeliveryStatus.Read,
    )

/** The one of an album that has the caption, else the first: an edit is for it. */
internal fun List<ChatMessage>.captioned(): ChatMessage? = firstOrNull { it.text.isNotEmpty() } ?: firstOrNull()

/** What an edit of the messages [keys] is for: one message, or an album by its caption. Null for several. */
internal fun ChatStore.State.editable(keys: Set<MessageKey>): ChatMessage? {
    val album = album(keys.firstOrNull() ?: return null)
    return album.captioned()?.takeIf { album.mapTo(HashSet()) { message -> message.key }.containsAll(keys) }
}

/**
 * The message of the album of [key] that has [emoji], else any reaction, else the first: the same emoji on two photos
 * of one album would look like one that cannot be taken back.
 */
internal fun ChatStore.State.reacted(key: MessageKey, emoji: String? = null): ChatMessage? =
    album(key).let { album ->
        album.firstOrNull { emoji in it.reactions.mine }
            ?: album.firstOrNull { emoji in it.reactions.peer }
            ?: album.firstOrNull { it.reactions.mine.isNotEmpty() || it.reactions.peer.isNotEmpty() }
            ?: album.firstOrNull()
    }

/** From a peer you never wrote to, and not tapped in this visit: only the blurred shape shows. */
internal fun ChatStore.State.covered(album: List<ChatMessage>): Boolean =
    album.any { it.photo?.covered == true && !it.contentRemoved } && album.none { it.key in uncovered }

/**
 * Forward takes texts, and photos that are all here and not covered. No files: the caption alone would go out as a
 * text.
 */
internal fun ChatStore.State.forwardable(message: ChatMessage): Boolean {
    val photo =
        message.photo
            ?: return message.voice == null && message.file == null && !message.needsUpdate && message.text.isNotEmpty()
    return photo.state == PhotoState.Complete && !covered(album(message.key))
}

internal fun ChatStore.State.albumKeys(key: MessageKey): Set<MessageKey> = album(key).mapTo(LinkedHashSet()) { it.key }

/**
 * Where the row of [key] ends in [ChatStore.State.entries]; -1 when it is gone. The list knows an album by its first
 * photo.
 */
internal fun ChatStore.State.lastOfRow(key: MessageKey): Int {
    val row = rows.firstOrNull { row -> row.any { it.key == key } } ?: return -1
    return entries.indexOfFirst { it.key == row.last().key }
}
