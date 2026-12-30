package com.yet1other.bit.feature.tab.settings.main.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.identity.MyIdentity
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.settings.model.ThemeMode

internal interface SettingsStore : Store<SettingsStore.Intent, SettingsStore.State, SettingsStore.Label> {

    sealed interface Intent {
        data class SetAvatar(val avatar: Avatar) : Intent

        /** Saved messages. */
        data object OpenSaved : Intent
    }

    data class State(
        val identity: MyIdentity? = null,
        val area: LiveArea = LiveArea(inArea = 0, bluetoothOn = null),
        val bluetooth: BluetoothPermission,
        /** How many chats are archived. */
        val archived: Int = 0,
        /** How many peers are blocked. */
        val blocked: Int = 0,
        val theme: ThemeMode = ThemeMode.System,
        val notificationsAllowed: Boolean,
        /** Null until it is read. */
        val notifyMessages: Boolean? = null,
    )

    sealed interface Label {
        /** The phone could not store the change; the state still shows what is stored. */
        data object NotSaved : Label

        data class OpenChat(val chat: ChatId) : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class IdentityLoaded(val identity: MyIdentity?) : Msg

        data class AreaLoaded(val area: LiveArea) : Msg

        data class BluetoothRead(val permission: BluetoothPermission) : Msg

        data class ArchivedLoaded(val count: Int) : Msg

        data class BlockedLoaded(val count: Int) : Msg

        data class ThemeLoaded(val theme: ThemeMode) : Msg

        data class NotificationPermissionRead(val allowed: Boolean) : Msg

        data class NotifyMessagesLoaded(val on: Boolean) : Msg
    }
}
