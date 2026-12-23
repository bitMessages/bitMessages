package com.yet1other.bit.feature.tab.main.search.mapper

import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.chat.LastMessage
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.feature.tab.main.search.store.SearchStore
import kotlin.time.Duration

internal fun SearchStore.State.toModel(origin: SearchComponent.Origin): SearchComponent.Model {
    val typed = query.isNotBlank()
    val results = searched.takeIf { typed && it.isNotBlank() }?.let { searched ->
        when (origin) {
            SearchComponent.Origin.Chats ->
                SearchComponent.Results(
                    query = searched,
                    chats = chats.search(searched, savedMessages = savedMessages),
                    people = emptyList(),
                )
            // Every proven peer has a private chat, so the people are the chats' peers, found by name only.
            SearchComponent.Origin.People ->
                SearchComponent.Results(query = searched, chats = emptyList(), people = chats.search(searched, byLine = false))
        }
    }
    // Nothing typed: the tab's whole list under Recent, so a tap there opens it the same way as a result. On Chats,
    // Saved messages comes first, as it does on the list.
    val everyone = if (active && !typed) {
        val onChats = origin == SearchComponent.Origin.Chats
        listOfNotNull(savedMessages?.takeIf { onChats }?.toHit(lineMatch = null)) +
            chats.map { it.toHit(nameMatch = null, last = it.lastMessage?.takeIf { onChats }, lineMatch = null) }
    } else {
        emptyList()
    }
    return SearchComponent.Model(
        active = active,
        query = query,
        recents = recents,
        everyone = everyone,
        results = results,
        searching = typed && searched != query.trim(),
    )
}

/**
 * Case-insensitive on the name, then (with [byLine]) on the last message. Names that start with the query come
 * first, then names that contain it, then chats found by their last message; inside each group the repository's
 * order (most recent activity first) stays.
 *
 * [savedMessages] (Chats only) is found by its last note alone, first among the chats found by their last message,
 * as it is first on the list. Its name is the UI's ("Saved messages"), so typing that name finds nothing, as on the
 * Chats list's own filter.
 */
internal fun List<ChatSummary>.search(
    query: String,
    byLine: Boolean = true,
    savedMessages: SavedSummary? = null,
): List<SearchComponent.ChatHit> {
    val needle = query.trim()
    if (needle.isEmpty()) return emptyList()
    val saved = savedMessages?.takeIf { byLine }?.let { summary ->
        val at = summary.lastText?.indexOf(needle, ignoreCase = true) ?: -1
        summary.takeIf { at >= 0 }?.toHit(lineMatch = at until at + needle.length)
    }
    val found = mapNotNull { chat ->
        val name = chat.peerCode.indexOf(needle, ignoreCase = true)
        val last = chat.lastMessage?.takeIf { byLine }
        val inLine = if (name < 0) last?.text?.indexOf(needle, ignoreCase = true) ?: -1 else -1
        val rank = when {
            name == 0 -> 0
            name > 0 -> 1
            inLine >= 0 -> 2
            else -> return@mapNotNull null
        }
        rank to chat.toHit(
            nameMatch = name.takeIf { it >= 0 }?.let { it until it + needle.length },
            last = last,
            lineMatch = inLine.takeIf { it >= 0 }?.let { it until it + needle.length },
        )
    }.sortedBy { it.first }.map { it.second }
    if (saved == null) return found
    val firstByLine = found.indexOfFirst { it.nameMatch == null }.takeIf { it >= 0 } ?: found.size
    return found.take(firstByLine) + saved + found.drop(firstByLine)
}

private fun SavedSummary.toHit(lineMatch: IntRange?) = SearchComponent.ChatHit(
    id = id,
    name = "",
    initials = "",
    colorIndex = null,
    nearby = false,
    nameMatch = null,
    line = lastText,
    lineMatch = lineMatch,
    kind = ChatKind.Saved,
    voice = lastVoice?.let(::voiceLength),
)

private fun ChatSummary.toHit(nameMatch: IntRange?, last: LastMessage?, lineMatch: IntRange?) = SearchComponent.ChatHit(
    id = id,
    name = peerCode,
    initials = peerCode.take(1),
    colorIndex = peerColorIndex(peerCode),
    nearby = nearby,
    nameMatch = nameMatch,
    line = last?.text,
    lineMatch = lineMatch,
    kind = ChatKind.Private(peerCode),
    voice = last?.voice?.let(::voiceLength),
    needsUpdate = last?.needsUpdate == true,
)

/** "0:12", rounded up as on the Chats row (ChatsStateMapper). */
private fun voiceLength(length: Duration): String {
    val seconds = (length.inWholeMilliseconds + 999) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/** Same identity colour as the Chats rows: the first fingerprint byte mod 8. */
private fun peerColorIndex(peerCode: String): Int? = peerCode.take(2).toIntOrNull(16)?.mod(8)
