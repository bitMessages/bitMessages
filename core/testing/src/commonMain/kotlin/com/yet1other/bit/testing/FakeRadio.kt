package com.yet1other.bit.testing

import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** A [BleRadio] on a [SimAir]. Commands take effect after a short virtual delay, as on a real stack. */
class FakeRadio
internal constructor(
    val name: String,
    private val air: SimAir,
    private val scope: CoroutineScope,
) : BleRadio {

    private val channel = Channel<RadioEvent>(Channel.UNLIMITED)
    override val events: Flow<RadioEvent> = channel.receiveAsFlow()

    var adapterOn = true
        private set

    internal var advertising = false
        private set

    private var scanJob: Job? = null
    private var retired = false

    init {
        deliver(RadioEvent.AdapterChanged(true))
    }

    internal fun deliver(event: RadioEvent) {
        if (!retired) channel.trySend(event)
    }

    internal fun retire() {
        retired = true
        scanJob?.cancel()
        advertising = false
    }

    /** Bluetooth off: every connection drops, scanning and advertising stop until the app starts them again. */
    fun setAdapter(on: Boolean) {
        if (on == adapterOn) return
        adapterOn = on
        if (!on) {
            air.dropAll(this)
            scanJob?.cancel()
            scanJob = null
            advertising = false
        }
        deliver(RadioEvent.AdapterChanged(on))
    }

    override fun startScan() {
        if (!adapterOn || scanJob?.isActive == true) return
        scanJob = scope.launch {
            while (true) {
                air.visibleTo(this@FakeRadio).forEach { deliver(RadioEvent.Discovered(RadioDeviceRef.Remote(it.name))) }
                delay(SCAN_INTERVAL_MS)
            }
        }
    }

    override fun stopScan() {
        scanJob?.cancel()
        scanJob = null
    }

    override fun startAdvertising() {
        if (adapterOn) advertising = true
    }

    override fun stopAdvertising() {
        advertising = false
    }

    override fun connect(ref: RadioDeviceRef.Remote) {
        scope.launch {
            delay(CONNECT_DELAY_MS)
            val connection = air.connect(this@FakeRadio, ref.id)
            if (connection == null) {
                deliver(RadioEvent.GattFailed(ref, "not reachable"))
                return@launch
            }
            deliver(RadioEvent.CentralConnected(ref))
            delay(SETUP_DELAY_MS)
            if (!connection.open) return@launch
            val segment = air.impairment.maxSegment
            // The central subscribes before its first write, so the server sees the subscription first.
            connection.peripheral.deliver(
                RadioEvent.PeripheralReady(RadioDeviceRef.Session(connection.sessionId), segment),
            )
            deliver(RadioEvent.CentralReady(ref, segment))
        }
    }

    override fun disconnect(ref: RadioDeviceRef) {
        scope.launch {
            delay(1)
            air.connectionFor(this@FakeRadio, ref)?.let(air::close)
        }
    }

    override suspend fun write(ref: RadioDeviceRef, segment: ByteArray): WriteResult {
        delay(air.impairment.writeDelayMs) // one connection event per write
        val connection =
            air.connectionFor(this, ref)
                ?: return if (ref is RadioDeviceRef.Session && !air.impairment.peripheralToldOfDisconnect) {
                    WriteResult.Sent // an iOS peripheral cannot tell: notifications to a gone central just vanish
                } else {
                    WriteResult.Disconnected
                }
        if (segment.size > air.impairment.maxSegment) return WriteResult.Failed("payload too large")
        air.carry(this, connection, segment)
        return WriteResult.Sent
    }

    private companion object {
        const val SCAN_INTERVAL_MS = 1_000L
        const val CONNECT_DELAY_MS = 50L
        const val SETUP_DELAY_MS = 100L
    }
}
