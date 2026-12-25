<!-- Draft for https://github.com/Reedyuk/blue-falcon/issues. Not posted. -->

# [android] A second service discovery leaves earlier characteristics stale ("not part of the active GATT")

## Summary

On Android, a `BluetoothCharacteristic` taken from one service discovery stops working after another discovery
on the same connection. `setNotificationSubscription` (and `writeCharacteristic` / `readCharacteristic`) then
return `Failed(IllegalArgumentException("Characteristic <uuid> is not part of the active GATT"))`, although the
connection is up and the characteristic is still on the remote device.

## Cause

Two discoveries run on one connection:

1. **The engine starts the first one.** `AndroidEngine(context, logger, autoDiscoverAllServicesAndCharacteristics
   = true)`: with this default, `onConnectionStateChange(STATE_CONNECTED)` enqueues `gatt.discoverServices()`
   (`AndroidEngine.kt`, 3.8.0, line 1388).
2. **The app starts the second one.** Following the README, the app calls `discoverServices(peripheral, …)` after
   `ConnectionStateUpdate(Connected)`. At that moment the first discovery has not finished, so
   `peripheral.services` is still empty and the app cannot tell that a discovery is already running.

Each `onServicesDiscovered` replaces `peripheral.services` with new wrappers around the new native
`BluetoothGattService` objects (Android rebuilds `gatt.services` on every discovery). A characteristic taken
after the first discovery wraps a native object that is no longer in the GATT, and
`fetchCharacteristic(…, exactNativeIdentity = true)` compares by object identity, so it is refused.

Seen in logcat on every connection (Pixel 6a, Android 17):

```
BluetoothGatt: onConnectionState() - status=0 connected=true
BluetoothGatt: discoverServices()        <- the engine (autoDiscover)
BluetoothGatt: onSearchComplete(…, 0)
BluetoothGatt: readRssi()
BluetoothGatt: discoverServices()        <- the app
BluetoothGatt: onSearchComplete(…, 0)
BluetoothGatt: configureMTU() …
BluetoothGatt: setCharacteristicNotification() - uuid: … enable: true   -> Failed: not part of the active GATT
```

## Versions

- Blue Falcon 3.8.0 (`blue-falcon-core`, `blue-falcon-engine-android`)
- Pixel 6a, Android 17 (SDK 37); remote: iPhone 16 Pro, iOS 27.2.1, GATT server through `CBPeripheralManager`
  (Blue Falcon peripheral). Not paired.

## Steps to reproduce

1. Create `AndroidEngine(context)` (default `autoDiscoverAllServicesAndCharacteristics = true`).
2. Connect to a peripheral that has a service `S` with a notify characteristic `C`.
3. On `ConnectionStateUpdate(Connected)` (while `peripheral.services` is still empty) call
   `discoverServices(peripheral, listOf(S))`.
4. Take `C` from the first `ServiceDiscoveryUpdate(phase = ServicesDiscovered)`.
5. After the second discovery completes, call `setNotificationSubscription(peripheral, C, enabled = true)`.

## Expected

`Updated(enabled = true)`: `C` is the same characteristic (same service UUID, characteristic UUID and instance
id) on the same connection.

## Actual

`NotificationSubscriptionResult.Failed(IllegalArgumentException("Characteristic … is not part of the active
GATT"))`. When the call races the second discovery: `Failed(IllegalStateException("Another Android GATT
operation is already in progress"))`.

## Proposed fix

- Resolve a characteristic in the current GATT by **service UUID + characteristic UUID + instance id**
  (`BluetoothGattCharacteristic.getInstanceId()`, and the service's instance id), not by object identity.
- Do **not start a new discovery while one is queued or running** for the same connection: `discoverServices`
  then waits for that discovery and returns its result (or is a no-op that the next `ServiceDiscoveryUpdate`
  answers).
- Document that, with `autoDiscoverAllServicesAndCharacteristics = true`, the app should wait for the
  `ServiceDiscoveryUpdate` instead of calling `discoverServices` itself.

## Our workaround

We pass "the engine discovers on connect" into our radio on Android: after `Connected` it waits up to 5 s for the
engine's own discovery and calls `discoverServices` only if none arrives. On iOS (the Apple engine does not
discover by itself) it calls `discoverServices` as before. We also look characteristics up again by UUID from
`peripheral.services` before each subscribe and write.

---

<!-- Second draft for https://github.com/Reedyuk/blue-falcon/issues. Not posted. -->

# [android] Unfiltered platform scan is downgraded to opportunistic after 30 minutes

`AndroidEngine.scan(filters, config)` always passes an empty `ScanFilter` to `BluetoothLeScanner.startScan` and
filters in software (the comment cites #222: some devices put their UUID only in service data). Android treats
that as an unfiltered scan and, after 30 minutes, moves it to opportunistic mode:

```
BtScan.ScanManager: regularScanTimeout(Client(<app>, ScannerId(2), mode[LOW_LATENCY, used=LOW_LATENCY])):
    Moving unfiltered scan to opportunistic scan
```

From then on the app gets results only while another app scans. In our app (Pixel 6a, Android 17, Blue Falcon
3.8.0) a peer that reconnected after 30 minutes of scanning was not seen for over 400 s.

**Proposed fix:** an option to pass the service UUIDs as native `ScanFilter`s (setServiceUuid, and
setServiceData for the #222 case), or a `ScanConfig` flag for it, so a filtered scan is not subject to the
timeout. **Our workaround:** stop and start the scan every 25 minutes.
