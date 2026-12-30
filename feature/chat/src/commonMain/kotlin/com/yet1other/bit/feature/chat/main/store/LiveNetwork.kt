package com.yet1other.bit.feature.chat.main.store

import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.feature.chat.main.ChatComponent.NoBluetooth

/**
 * Whether the Live area can say anything about people. [bluetoothOn]: null while it is not known; false also without
 * the [permission].
 */
internal data class LiveNetwork(val permission: BluetoothPermission? = null, val bluetoothOn: Boolean? = null) {

    /** What is in the way, the permission first. */
    val missing: NoBluetooth?
        get() =
            when (permission) {
                null -> null
                BluetoothPermission.NotAsked,
                BluetoothPermission.Denied -> NoBluetooth.NotAllowed
                BluetoothPermission.LocationOff -> NoBluetooth.LocationOff
                BluetoothPermission.Granted -> NoBluetooth.Off.takeIf { bluetoothOn == false }
            }

    /** Only now does a 0 mean that nobody is there. */
    val counts: Boolean
        get() = missing == null && bluetoothOn == true
}
