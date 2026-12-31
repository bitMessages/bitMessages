package com.yet1other.bit.transport.radio

/** A remote BLE endpoint as the radio names it. Never logged (architecture §9.2: no device identifiers). */
sealed interface RadioDeviceRef {
    val id: String

    /** A remote peripheral we connect to as central (Android: address, iOS: peripheral identifier). */
    data class Remote(override val id: String) : RadioDeviceRef

    /** A remote central connected to our GATT server (a Blue Falcon peripheral session). */
    data class Session(override val id: String) : RadioDeviceRef
}
