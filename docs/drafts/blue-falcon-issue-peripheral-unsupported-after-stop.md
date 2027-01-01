# Apple peripheral: a second start with a restoration identifier in one process reports "unsupported"

Draft, not posted. Blue Falcon 3.8.2, iOS.

## Observed

1. A process creates a peripheral with `PeripheralConfig.restorationIdentifier` set and starts it. It works.
2. It calls `stop()`.
3. Later, a new `BlueFalconPeripheral` instance in the same process calls `start()` with the same identifier.

Every such start fails within about 20 ms with `ApplePeripheralOperationException: Apple peripheral powered-on state
failed`, caused by `ApplePeripheralUnavailableException: Apple BLE peripheral is unsupported`. Five starts over 7.6 s
all failed, each with a new `CBPeripheralManager`. Bluetooth was on, and a central manager in the same process scanned
and connected at the same time. Bluetooth off and on in Settings 2 min 45 s later did not help: five more starts, all
refused. Only a new process recovered.

## Not known

- Whether the first `CBPeripheralManager` was still alive. `stop()` drops the library's reference to it; the library has
  no way to close it, and in Kotlin/Native its release depends on the garbage collector.
- Whether iOS would accept the second manager without a restoration identifier, or with another one.
- Whether the same happens with one `BlueFalconPeripheral` instance stopped and started again.

## What would help

- Keeping one `CBPeripheralManager` per restoration identifier for the life of the process and reusing it across
  `stop()` and `start()` (Apple's documentation treats the identifier as naming one manager).
- The rollback after a failed power-on wait calls `stopAdvertising` and `removeAllServices` on a manager that is not
  powered on, which logs two "API MISUSE" lines.
