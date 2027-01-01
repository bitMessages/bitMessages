# Apple peripheral: a second start with a restoration identifier in one process reports "unsupported"

Draft, not posted. Blue Falcon 3.8.2, iOS.

## Observed

1. A process creates a peripheral with `PeripheralConfig.restorationIdentifier` set and starts it. It works.
2. It calls `stop()`.
3. Later, the same `BlueFalconPeripheral` instance calls `start()` with the same identifier.

Every such start fails within about 20 ms with `ApplePeripheralOperationException: Apple peripheral powered-on state
failed`, caused by `ApplePeripheralUnavailableException: Apple BLE peripheral is unsupported`. Five starts over 7.6 s
all failed, each with a new `CBPeripheralManager`. Bluetooth was on, and a central manager in the same process scanned
and connected at the same time. Bluetooth off and on in Settings 2 min 45 s later did not help: five more starts, all
refused.

A start without an identifier works at once: 60 ms after a refusal. A stop and a start with the identifier after that
worked too, in the same process (seen once). Bluetooth off and on alone is enough to get the first refusal.

## Not known

- Whether the first `CBPeripheralManager` was still alive. `stop()` drops the library's reference to it; the library has
  no way to close it, and in Kotlin/Native its release depends on the garbage collector.
- Whether the library or the app still held it.

## What would help

- Keeping one `CBPeripheralManager` per restoration identifier for the life of the process and reusing it across
  `stop()` and `start()` (Apple's documentation treats the identifier as naming one manager).
- The rollback after a failed power-on wait calls `stopAdvertising` and `removeAllServices` on a manager that is not
  powered on, which logs two "API MISUSE" lines.
