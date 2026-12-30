package com.yet1other.bit.domain.device

import kotlinx.coroutines.flow.StateFlow

/** Asks for and reports the Bluetooth permission (C1 permissions step, architecture §7.3). */
interface BluetoothAccess {
    val permission: StateFlow<BluetoothPermission>

    /** Shows the system prompt when the system still allows one, and returns the result. */
    suspend fun request(): BluetoothPermission

    /** Opens this app's page in the system settings ("Bluetooth is needed"). */
    fun openSettings()

    /** Opens the system location switch (Android 10 and 11, [BluetoothPermission.LocationOff]). */
    fun openLocationSettings() = Unit
}
