package com.yet1other.bit.transport.radio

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
