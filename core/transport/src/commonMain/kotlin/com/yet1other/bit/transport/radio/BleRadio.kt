package com.yet1other.bit.transport.radio

import kotlinx.coroutines.flow.Flow

/** A remote BLE endpoint as the radio names it. Never logged (architecture §9.2: no device identifiers). */
sealed interface RadioDeviceRef {
    val id: String

    /** A remote peripheral we connect to as central (Android: address, iOS: peripheral identifier). */
    data class Remote(override val id: String) : RadioDeviceRef

    /** A remote central connected to our GATT server (a Blue Falcon peripheral session). */
    data class Session(override val id: String) : RadioDeviceRef
}

sealed interface RadioEvent {
    data class AdapterChanged(val on: Boolean) : RadioEvent

    /** An advertisement with our service UUID (scans are always filtered). */
    data class Discovered(val ref: RadioDeviceRef.Remote) : RadioEvent

    /**
     * Measurement only: the first advertisement of [ref] since its last link loss, [atMs] on the app's monotonic clock.
     * [Discovered] may come later. A repeat is harmless. Optional for a radio.
     */
    data class Advertised(val ref: RadioDeviceRef.Remote, val atMs: Long) : RadioEvent

    /** Central role: the GATT connection is up; setup (services, CCCD, MTU) runs next. */
    data class CentralConnected(val ref: RadioDeviceRef.Remote) : RadioEvent

    /**
     * Central role: all GATT work is done (architecture §8.1); [maxSegment] is the write size. [atMs]: when, on the
     * app's monotonic clock (null: the link manager takes the time).
     */
    data class CentralReady(val ref: RadioDeviceRef.Remote, val maxSegment: Int, val atMs: Long? = null) : RadioEvent

    /** Peripheral role: a central subscribed to `tx`; [maxSegment] is the notification size. [atMs] as above. */
    data class PeripheralReady(val ref: RadioDeviceRef.Session, val maxSegment: Int, val atMs: Long? = null) :
        RadioEvent

    data class GattFailed(val ref: RadioDeviceRef, val reason: String) : RadioEvent {
        companion object {
            /** The device answered but lacks our service: its app is not running (killed, not yet relaunched). */
            const val SERVICE_MISSING = "service missing"
        }
    }

    data class Disconnected(val ref: RadioDeviceRef) : RadioEvent

    /** One GATT write (peripheral role) or notification (central role), in arrival order per ref. */
    class SegmentReceived(val ref: RadioDeviceRef, val bytes: ByteArray) : RadioEvent
}

sealed interface WriteResult {
    data object Sent : WriteResult

    data object Disconnected : WriteResult

    data class Failed(val reason: String) : WriteResult
}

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
