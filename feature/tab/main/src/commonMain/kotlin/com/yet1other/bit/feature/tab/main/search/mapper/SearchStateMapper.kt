package com.yet1other.bit.feature.tab.main.search.mapper

import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.feature.tab.main.search.store.SearchStore

internal fun SearchStore.State.toModel(origin: SearchComponent.Origin): SearchComponent.Model {
    val typed = query.isNotBlank()
    val results = searched.takeIf { typed && it.isNotBlank() }?.let { searched ->
        when (origin) {
            SearchComponent.Origin.Chats ->
                SearchComponent.Results(query = searched, chats = chats.search(searched), people = emptyList())
            // Every proven peer has a private chat, so the people are the chats' peers, found by name only.
            SearchComponent.Origin.People ->
                SearchComponent.Results(query = searched, chats = emptyList(), people = chats.search(searched, byLine = false))
        }
    }
    // Nothing typed: the tab's whole list under Recent, so a tap there opens it the same way as a result.
    val everyone = if (active && !typed) {
        chats.map { it.toHit(nameMatch = null, line = it.lastMessage?.text?.takeIf { origin == SearchComponent.Origin.Chats }, lineMatch = null) }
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
 */
internal fun List<ChatSummary>.search(query: String, byLine: Boolean = true): List<SearchComponent.ChatHit> {
    val needle = query.trim()
    if (needle.isEmpty()) return emptyList()
    return mapNotNull { chat ->
        val name = chat.peerCode.indexOf(needle, ignoreCase = true)
        val line = chat.lastMessage?.text?.takeIf { byLine }
        val inLine = if (name < 0) line?.indexOf(needle, ignoreCase = true) ?: -1 else -1
        val rank = when {
            name == 0 -> 0
            name > 0 -> 1
            inLine >= 0 -> 2
            else -> return@mapNotNull null
        }
        rank to chat.toHit(
            nameMatch = name.takeIf { it >= 0 }?.let { it until it + needle.length },
            line = line,
            lineMatch = inLine.takeIf { it >= 0 }?.let { it until it + needle.length },
        )
    }.sortedBy { it.first }.map { it.second }
}

private fun ChatSummary.toHit(nameMatch: IntRange?, line: String?, lineMatch: IntRange?) = SearchComponent.ChatHit(
    id = id,
    name = peerCode,
    initials = peerCode.take(1),
    colorIndex = peerColorIndex(peerCode),
    nearby = nearby,
    nameMatch = nameMatch,
    line = line,
    lineMatch = lineMatch,
)

/** Same identity colour as the Chats rows: the first fingerprint byte mod 8. */
private fun peerColorIndex(peerCode: String): Int? = peerCode.take(2).toIntOrNull(16)?.mod(8)
