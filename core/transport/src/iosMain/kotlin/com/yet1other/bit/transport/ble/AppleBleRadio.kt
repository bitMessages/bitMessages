package com.yet1other.bit.transport.ble

import com.yet1other.bit.transport.PowerProfiles
import com.yet1other.bit.transport.radio.BleRadio
import dev.bluefalcon.engine.apple.AppleEngine
import dev.bluefalcon.engine.apple.AppleEngineConfiguration
import dev.bluefalcon.peripheral.BlueFalconPeripheral
import dev.bluefalcon.peripheral.apple.createBlueFalconPeripheral
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The names under which iOS keeps our scan and our GATT server for an app that it removed from memory (ADR-059). Fixed:
 * iOS hands them back only to managers with the same names. Without the two Bluetooth modes in `UIBackgroundModes`
 * CoreBluetooth throws on them.
 */
private const val SCAN_RESTORATION_ID = "com.yet1other.bit.scan"
const val SERVER_RESTORATION_ID = "com.yet1other.bit.server"

/**
 * The process-wide radio of the iOS app (provided by `NativeAppGraph`). CoreBluetooth takes no scan power from
 * [profiles]: a change means one fresh scan, which reports every neighbor again.
 *
 * Making it shows the system's Bluetooth question if it was not answered yet, so it is made only after the answer.
 */
fun appleBleRadio(profiles: PowerProfiles): BleRadio =
    BlueFalconRadio(
        engine = AppleEngine(AppleEngineConfiguration(restorationIdentifier = SCAN_RESTORATION_ID)),
        peripheral = OneServerAtATime(createBlueFalconPeripheral()),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        reportsOncePerScan = true, // in the background; in front reports repeat, and a fresh scan does no harm
        profiles = profiles,
        serverRestorationId = SERVER_RESTORATION_ID,
    )

/**
 * Blue Falcon makes a new `CBPeripheralManager` at each start and only drops the old one at a stop, so the old one
 * lives until Kotlin's garbage collector comes by. Two with one restoration identifier in a process are undefined, so
 * the collector comes here, before the next start can (a wipe, a server restart, Bluetooth off and on).
 */
@OptIn(NativeRuntimeApi::class)
private class OneServerAtATime(private val server: BlueFalconPeripheral) : BlueFalconPeripheral by server {
    override suspend fun stop() =
        try {
            server.stop()
        } finally {
            GC.collect()
        }
}
