package com.yet1other.bit.domain.device

/**
 * The platform permission for Bluetooth: "Nearby devices" on Android 12+, location below it, Bluetooth on iOS.
 * [LocationOff]: Android 10 and 11 only, the permission is granted but location services are off, and BLE scans find
 * nothing until they are on.
 */
enum class BluetoothPermission {
    NotAsked,
    Granted,
    Denied,
    LocationOff,
}
