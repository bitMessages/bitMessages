package com.yet1other.bit.transport

/** Android's scan and advertise modes. iOS sets its own intervals and ignores it. */
enum class RadioPower {
    LowLatency,
    Balanced,
    LowPower,
}
