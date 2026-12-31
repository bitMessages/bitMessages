package com.yet1other.bit.transport.ble

import com.yet1other.bit.transport.PowerProfiles
import com.yet1other.bit.transport.radio.BleRadio
import dev.bluefalcon.engine.apple.AppleEngine
import dev.bluefalcon.peripheral.apple.createBlueFalconPeripheral
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The process-wide radio of the iOS app (provided by `NativeAppGraph`). CoreBluetooth takes no scan power from
 * [profiles]: a change means one fresh scan, which reports every neighbor again.
 */
fun appleBleRadio(profiles: PowerProfiles): BleRadio =
    BlueFalconRadio(
        engine = AppleEngine(),
        peripheral = createBlueFalconPeripheral(),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        reportsOncePerScan = true, // in the background; in front reports repeat, and a fresh scan does no harm
        profiles = profiles,
    )
