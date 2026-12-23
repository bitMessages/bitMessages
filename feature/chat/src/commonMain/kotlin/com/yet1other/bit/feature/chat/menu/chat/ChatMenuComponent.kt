package com.yet1other.bit.feature.chat.menu.chat

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.ChatCapabilities

/**
 * The chat's more-options menu under the top bar (Chat.dc.html "menu", "muted-menu").
 *
 * In the code (M2): [ChatMenuItem.ViewProfile] and [ChatMenuItem.Search] (Telegram's search in a chat, over the
 * messages on this phone). Beyond the code, filled only by [PreviewChatMenuComponent]: Mute and Unmute (a chat flag,
 * M4), Clear history on this phone (M4), Block (M5).
 */
interface ChatMenuComponent {
    val model: Value<Model>

    fun onItemClicked(item: ChatMenuItem)

    /** The scrim, back or Escape. */
    fun onDismissed()

    /** [items] in design order. */
    data class Model(val items: List<ChatMenuItem>)

    enum class ChatMenuItem {
        /** person "View profile". */
        ViewProfile,

        /** search "Search": the search bar replaces the top bar. */
        Search,

        /** notifications_off "Mute". */
        Mute,

        /** notifications_active "Unmute". */
        Unmute,

        /** delete_sweep "Clear history on this phone", error colour. */
        ClearHistory,

        /** block "Block". */
        Block,
    }

    sealed interface Output {
        data object Dismissed : Output

        data class ItemClicked(val item: ChatMenuItem) : Output
    }

    fun interface Factory {
        /** [can] decides View profile and Search. */
        operator fun invoke(componentContext: ComponentContext, can: ChatCapabilities, onOutput: (Output) -> Unit): ChatMenuComponent
    }
}
