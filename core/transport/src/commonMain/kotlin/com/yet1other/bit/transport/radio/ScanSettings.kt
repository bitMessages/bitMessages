package com.yet1other.bit.transport.radio

import com.yet1other.bit.transport.PowerProfile
import com.yet1other.bit.transport.RadioPower

/** What of a [PowerProfile] the platform scan takes; only a change of these restarts it. */
internal data class ScanSettings(val platformFilter: Boolean, val power: RadioPower)

internal val PowerProfile.scanSettings
    get() = ScanSettings(platformScanFilter, scanPower)
