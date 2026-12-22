package com.yet1other.bit.feature.tab.main.search

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatKind

/** Fixed search states for previews and screenshots. */
class PreviewSearchComponent(
    model: SearchComponent.Model = closed(),
    override val origin: SearchComponent.Origin = SearchComponent.Origin.Chats,
) : SearchComponent {
    override val model: Value<SearchComponent.Model> = MutableValue(model)
    override val backProgress: Value<Float> = MutableValue(0f)

    override fun onOpen() = Unit
    override fun onQueryChanged(query: String) = Unit
    override fun onSearchSubmitted() = Unit
    override fun onRecentClicked(query: String) = Unit
    override fun onRecentRemoved(query: String) = Unit
    override fun onRecentsCleared() = Unit
    override fun onResultClicked(id: ChatId) = Unit
    override fun onCloseClicked() = Unit

    companion object {
        /** The button in the bar (frame 1). */
        fun closed() = SearchComponent.Model(
            active = false,
            query = "",
            recents = emptyList(),
            everyone = emptyList(),
            results = null,
            searching = false,
        )

        /** Open, nothing typed (frame 3). */
        fun empty() = SearchComponent.Model(
            active = true,
            query = "",
            recents = listOf("sa", "water", "Levan"),
            everyone = listOf(
                SearchComponent.ChatHit(ChatId(1), "Levan · 0D44", "L", 5, nearby = true, nameMatch = null, line = "Sam is with me", lineMatch = null, kind = ChatKind.Private("0D44")),
                SearchComponent.ChatHit(ChatId(2), "Nika · 91C0", "N", 1, nearby = false, nameMatch = null, line = "ok", lineMatch = null, kind = ChatKind.Private("91C0")),
            ),
            results = null,
            searching = false,
        )

        /** Typing "sa" on Chats (frame 10, phase 1). */
        fun results() = SearchComponent.Model(
            active = true,
            query = "sa",
            recents = emptyList(),
            everyone = emptyList(),
            results = SearchComponent.Results(
                query = "sa",
                chats = listOf(
                    SearchComponent.ChatHit(ChatId(1), "Sara · 3F2A", "S", 3, true, 0..1, "On my way to the shelter", null, kind = ChatKind.Private("3F2A")),
                    SearchComponent.ChatHit(ChatId(4), "Giorgi · 77B1", "G", 7, false, null, "Is the road safe now?", 13..14, kind = ChatKind.Private("77B1")),
                ),
                people = emptyList(),
            ),
            searching = false,
        )

        /** Typing "sa" on People (frame 8). */
        fun people() = SearchComponent.Model(
            active = true,
            query = "sa",
            recents = emptyList(),
            everyone = emptyList(),
            results = SearchComponent.Results(
                query = "sa",
                chats = emptyList(),
                people = listOf(
                    SearchComponent.ChatHit(ChatId(1), "Sara · 3F2A", "S", 3, true, 0..1, null, null, kind = ChatKind.Private("3F2A")),
                    SearchComponent.ChatHit(ChatId(5), "Salome · A1E9", "S", 1, false, 0..1, null, null, kind = ChatKind.Private("A1E9")),
                ),
            ),
            searching = false,
        )

        /** No results (frame 11). */
        fun none() = SearchComponent.Model(
            active = true,
            query = "zebra",
            recents = emptyList(),
            everyone = emptyList(),
            results = SearchComponent.Results(query = "zebra", chats = emptyList(), people = emptyList()),
            searching = false,
        )
    }
}
