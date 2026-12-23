package com.yet1other.bit.feature.tab.settings.page.notifications.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.device.NotificationPermission

internal interface NotificationsStore : Store<NotificationsStore.Intent, NotificationsStore.State, Nothing> {

    sealed interface Intent {
        data object Allow : Intent
        data object ToggleMessages : Intent
        data object ToggleTextOnLockScreen : Intent
    }

    data class State(
        val permission: NotificationPermission,
        val messages: Boolean = true,
        val textOnLockScreen: Boolean = false,
    )

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class PermissionRead(val permission: NotificationPermission) : Msg
        data class MessagesLoaded(val on: Boolean) : Msg
        data class TextOnLockScreenLoaded(val on: Boolean) : Msg
    }
}
