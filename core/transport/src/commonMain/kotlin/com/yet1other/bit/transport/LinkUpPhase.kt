package com.yet1other.bit.transport

/** A step of getting a link up, in this order. There is no L2CAP step before M7. */
enum class LinkUpPhase {
    /** Central only: the first advertisement of the device since its own last link loss or failed connect. */
    AdvertisementSeen,

    /** Central only. */
    ConnectStarted,

    /** Central: all GATT setup is done. Peripheral: the central subscribed (or wrote to us). */
    GattReady,

    /** LINK_HELLO exchanged. */
    Ready,
}
