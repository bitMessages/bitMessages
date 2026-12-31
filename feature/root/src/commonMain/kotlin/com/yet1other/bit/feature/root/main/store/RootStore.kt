package com.yet1other.bit.feature.root.main.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.settings.model.Appearance
import com.yet1other.bit.domain.settings.model.ChatBackground
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.domain.wipe.WipeState

/** What the root's navigation follows. Which screen is shown, and whether C11 is open, only the component knows. */
internal interface RootStore : Store<RootStore.Intent, RootStore.State, RootStore.Label> {

    sealed interface Intent {
        /**
         * The tabs will start on chat [id]: is it there? Read when the identity is ready, answered in
         * [State.startChat].
         */
        data class CheckStartChat(val id: ChatId) : Intent

        /** Chat [id] was asked for while the tabs are there; answered with [Label.OpenChat]. */
        data class OpenChat(val id: ChatId) : Intent
    }

    data class State(
        val identity: IdentityState = IdentityState.Loading,
        val wipe: WipeState,
        val theme: ThemeMode = ThemeMode.System,
        /**
         * Until the settings are read there is no chat background: a restored chat is on the screen before them, and
         * for one who chose none the default would show for a moment.
         */
        val appearance: Appearance = Appearance(chatBackground = ChatBackground.None),
        /** The answer to the last [Intent.CheckStartChat]; null until it is there. */
        val startChat: StartChat? = null,
    )

    /**
     * [canOpen] is false when the chat is gone or a wipe started; [invited]: it is an invitation that is not answered
     * yet.
     */
    data class StartChat(val id: ChatId, val canOpen: Boolean, val invited: Boolean = false)

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class IdentityChanged(val identity: IdentityState) : Msg

        data class WipeChanged(val wipe: WipeState) : Msg

        data class ThemeLoaded(val theme: ThemeMode) : Msg

        data class AppearanceLoaded(val appearance: Appearance) : Msg

        data class StartChatChecked(val startChat: StartChat?) : Msg
    }

    sealed interface Label {
        data class OpenChat(val id: ChatId, val invited: Boolean = false) : Label
    }
}
