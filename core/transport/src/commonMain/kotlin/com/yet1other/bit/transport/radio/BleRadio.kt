package com.yet1other.bit.transport.radio

import kotlinx.coroutines.flow.Flow

/**
 * The platform BLE adapter (Blue Falcon on Android and iOS, ADR-003). Raw events in, raw commands out, no policy: the
 * link manager decides what to connect, when to retry and when to close. Commands never block; their outcomes come back
 * as [events]. The test double is `FakeRadio` in `:core:testing`.
 */
interface BleRadio {
    val events: Flow<RadioEvent>

    fun startScan()

    fun stopScan()

    fun startAdvertising()

    fun stopAdvertising()

    /** Connects as central and runs the GATT setup: [RadioEvent.CentralConnected], then Ready or GattFailed. */
    fun connect(ref: RadioDeviceRef.Remote)

    fun disconnect(ref: RadioDeviceRef)

    /**
     * One segment, at most the link's `maxSegment` bytes: a write without response (central) or a notification
     * (peripheral). Suspends while the platform is backpressured, so one write is outstanding per link (architecture
     * §8.5).
     */
    suspend fun write(ref: RadioDeviceRef, segment: ByteArray): WriteResult
}
