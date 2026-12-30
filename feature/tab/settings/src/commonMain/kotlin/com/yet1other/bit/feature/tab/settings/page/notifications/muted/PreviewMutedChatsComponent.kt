package com.yet1other.bit.feature.tab.settings.page.notifications.muted

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.tab.settings.ChatTitle
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.MutedChatsComponent.Item
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.MutedChatsComponent.Model
import com.yet1other.bit.feature.tab.settings.page.notifications.muted.MutedChatsComponent.Notice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/** For Compose previews and UI tests: a group and a person; with [empty] nobody. Unmute takes one away. */
class PreviewMutedChatsComponent(empty: Boolean = false, private val onBack: () -> Unit = {}) : MutedChatsComponent {
    private val all =
        listOf(
            Item(ChatId(1), ChatTitle.Group("Market square"), Avatar.Emoji(index = 5, color = 27)),
            Item(ChatId(2), ChatTitle.Person(PeerName("Dato", "2208")), Avatar.Shape(index = 7, color = 4)),
        )
    private val state = MutableValue(Model(if (empty) emptyList() else all))
    override val model: Value<Model> = state

    private val events = MutableSharedFlow<Notice>(extraBufferCapacity = 1)
    override val notices: Flow<Notice> = events

    override fun onUnmuteClicked(chat: ChatId) {
        val item = state.value.chats?.firstOrNull { it.chat == chat } ?: return
        state.value = Model(state.value.chats?.minus(item))
        events.tryEmit(Notice.Unmuted(item.title))
    }

    override fun onBackClicked() = onBack()
}
