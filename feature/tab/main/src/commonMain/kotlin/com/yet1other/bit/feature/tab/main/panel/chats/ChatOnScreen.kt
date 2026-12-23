package com.yet1other.bit.feature.tab.main.panel.chats

import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.doOnResume
import com.yet1other.bit.domain.chat.ChatId
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The chat the user is looking at: its messages make no notification (ADR-058). The Chats panels set it from the
 * lifecycle of the open chat, which is resumed only while it is visible in the app in front: not under another tab or
 * a profile, not in the background. Beside the list on a wide window it counts.
 */
@SingleIn(AppScope::class)
@Inject
class ChatOnScreen {
    private val state = MutableStateFlow<ChatId?>(null)

    val chat: StateFlow<ChatId?> = state.asStateFlow()

    /** When one chat replaces another, the old one may pause after the new one resumed: it must not take it away. */
    internal fun follow(lifecycle: Lifecycle, id: ChatId) {
        lifecycle.doOnResume { state.value = id }
        lifecycle.doOnPause { state.compareAndSet(id, null) }
    }
}
