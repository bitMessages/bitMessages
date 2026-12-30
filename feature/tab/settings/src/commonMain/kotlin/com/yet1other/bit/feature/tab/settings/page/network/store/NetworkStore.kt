package com.yet1other.bit.feature.tab.settings.page.network.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.live.LiveArea

internal interface NetworkStore : Store<NetworkStore.Intent, NetworkStore.State, NetworkStore.Label> {

    sealed interface Intent {
        data object ToggleBackground : Intent

        /** Ends what keeps the phone from finding people. */
        data object Fix : Intent
    }

    data class State(
        val bluetooth: BluetoothPermission,
        val area: LiveArea = LiveArea(inArea = 0, bluetoothOn = null),
        val background: Boolean = true,
    )

    sealed interface Label {
        /** The phone could not store the change; the state still shows what is stored. */
        data object NotSaved : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class BackgroundLoaded(val on: Boolean) : Msg

        data class BluetoothRead(val permission: BluetoothPermission) : Msg

        data class AreaLoaded(val area: LiveArea) : Msg
    }
}
