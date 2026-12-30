package com.yet1other.bit.feature.tab.main.search

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName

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
        /** The closed field over the bar. */
        fun closed() =
            SearchComponent.Model(
                active = false,
                query = "",
                recents = emptyList(),
                everyone = emptyList(),
                results = null,
                searching = false,
            )

        /** Open, nothing typed (frame 3). */
        fun empty() =
            SearchComponent.Model(
                active = true,
                query = "",
                recents = listOf("sa", "water", "Levan"),
                everyone =
                    listOf(
                        hit(1, "Levan", "0D44", Avatar.Letter(color = 11), true, null, "Sam is with me", null),
                        hit(2, "Nika", "91C0", Avatar.Shape(index = 12, color = 4), false, null, "ok", null),
                    ),
                results = null,
                searching = false,
            )

        /** Typing "sa" on Chats (frame 10, phase 1). */
        fun results() =
            SearchComponent.Model(
                active = true,
                query = "sa",
                recents = emptyList(),
                everyone = emptyList(),
                results =
                    SearchComponent.Results(
                        query = "sa",
                        chats =
                            listOf(
                                hit(
                                    1,
                                    "Sara",
                                    "3F2A",
                                    Avatar.Emoji(index = 28, color = 7),
                                    true,
                                    0..1,
                                    "On my way to the shelter",
                                    null,
                                ),
                                hit(
                                    4,
                                    "Giorgi",
                                    "77B1",
                                    Avatar.Shape(index = 57, color = 17),
                                    false,
                                    null,
                                    "Is the road safe now?",
                                    13..14,
                                ),
                            ),
                        people = emptyList(),
                    ),
                searching = false,
            )

        /** Typing "sa" on People (frame 8). */
        fun people() =
            SearchComponent.Model(
                active = true,
                query = "sa",
                recents = emptyList(),
                everyone = emptyList(),
                results =
                    SearchComponent.Results(
                        query = "sa",
                        chats = emptyList(),
                        people =
                            listOf(
                                hit(1, "Sara", "3F2A", Avatar.Emoji(index = 28, color = 7), true, 0..1, null, null),
                                hit(5, "Salome", "A1E9", Avatar.Shape(index = 24, color = 15), false, 0..1, null, null),
                            ),
                    ),
                searching = false,
            )

        /** No results (frame 11). */
        fun none() =
            SearchComponent.Model(
                active = true,
                query = "zebra",
                recents = emptyList(),
                everyone = emptyList(),
                results = SearchComponent.Results(query = "zebra", chats = emptyList(), people = emptyList()),
                searching = false,
            )

        private fun hit(
            id: Long,
            nickname: String,
            code: String,
            avatar: Avatar,
            nearby: Boolean,
            match: IntRange?,
            line: String?,
            lineMatch: IntRange?,
        ) =
            PeerId(code.toLong(16) shl 48).let { peer ->
                val name = PeerName(nickname, peer.code)
                SearchComponent.ChatHit(
                    ChatId(id),
                    name,
                    name.initial,
                    peer.colorIndex,
                    nearby,
                    nicknameMatch = match,
                    codeMatch = null,
                    line,
                    lineMatch,
                    avatar,
                    ChatKind.Private(peer.code),
                )
            }
    }
}
