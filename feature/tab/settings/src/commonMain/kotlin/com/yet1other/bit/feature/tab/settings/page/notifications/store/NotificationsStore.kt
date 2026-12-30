package com.yet1other.bit.feature.tab.settings.page.notifications.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.device.NotificationPermission

internal interface NotificationsStore :
    Store<NotificationsStore.Intent, NotificationsStore.State, NotificationsStore.Label> {

    sealed interface Intent {
        data object Allow : Intent

        data object ToggleMessages : Intent

        data object ToggleTextOnLockScreen : Intent
    }

    data class State(
        val permission: NotificationPermission,
        val messages: Boolean = true,
        val textOnLockScreen: Boolean = false,
        /** How many chats are muted; null until it is known. */
        val muted: Int? = null,
    )

    sealed interface Label {
        /** The phone could not store the change; the state still shows what is stored. */
        data object NotSaved : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class PermissionRead(val permission: NotificationPermission) : Msg

        data class MessagesLoaded(val on: Boolean) : Msg

        data class TextOnLockScreenLoaded(val on: Boolean) : Msg

        data class MutedLoaded(val count: Int) : Msg
    }
}
