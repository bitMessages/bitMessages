package com.yet1other.bit.feature.tab.chats.page.archive

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.datetime.DayOfWeek

/** For Compose previews and UI tests: the design's two archived chats. Unarchive and Delete remove the row. */
class PreviewArchiveComponent(
    rows: List<ChatsComponent.Row> = sampleRows,
    private val onOutput: (ArchiveComponent.Output) -> Unit = {},
) : ArchiveComponent {
    private val state =
        MutableValue(
            ArchiveComponent.Model(rows = rows, actions = ArchiveComponent.Action.entries.toSet()),
        )
    override val model: Value<ArchiveComponent.Model> = state
    override val notSaved: Flow<Unit> = emptyFlow()

    override fun onChatClicked(id: ChatId) = Unit

    override fun onChatAction(id: ChatId, action: ArchiveComponent.Action) {
        val model = state.value
        state.value =
            when (action) {
                ArchiveComponent.Action.Unarchive,
                ArchiveComponent.Action.Delete ->
                    model.rows.filterNot { it.id == id }.let { rows -> model.copy(rows = rows, empty = rows.isEmpty()) }
                ArchiveComponent.Action.Mute ->
                    model.copy(rows = model.rows.map { if (it.id == id) it.copy(muted = !it.muted) else it })
            }
    }

    override fun onBackClicked() = onOutput(ArchiveComponent.Output.Back)

    private companion object {
        val sampleRows =
            listOf(
                ChatsComponent.Row(
                    id = ChatId(7),
                    name = "Market square",
                    initials = "M",
                    colorIndex = null,
                    avatar = Avatar.Shape(index = 12, color = 7),
                    kind = ChatKind.Group,
                    reach = ChatsComponent.Reach.OutOfRange,
                    pinned = false,
                    muted = false,
                    unread = 0,
                    preview =
                        ChatsComponent.Preview.Message(
                            "Closing in 10 minutes",
                            mine = false,
                            sender = "Giorgi",
                            status = null,
                        ),
                    time = ChatsComponent.Time.ThisWeek(DayOfWeek.SATURDAY),
                ),
                ChatsComponent.Row(
                    id = ChatId(8),
                    name = "Dato",
                    initials = "D",
                    colorIndex = 6,
                    kind = ChatKind.Private(peerCode = "56B0"),
                    reach = ChatsComponent.Reach.OutOfRange,
                    pinned = false,
                    muted = true,
                    unread = 1,
                    preview =
                        ChatsComponent.Preview.Message(
                            "Ok, see you next week",
                            mine = false,
                            sender = null,
                            status = null,
                        ),
                    time = ChatsComponent.Time.ThisWeek(DayOfWeek.THURSDAY),
                    peer = PeerName("Dato", "56B0"),
                    avatar = Avatar.Shape(index = 70, color = 8),
                ),
            )
    }
}
