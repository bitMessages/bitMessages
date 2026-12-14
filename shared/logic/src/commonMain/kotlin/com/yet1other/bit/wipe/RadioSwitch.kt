package com.yet1other.bit.wipe

import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile

/**
 * The one platform radio, handed to the graph as a generation that the emergency wipe can switch off (step 1 of
 * architecture §6.6) without a stop in the mesh runtime, which has none yet (interim until `MeshRuntime.stop()`).
 *
 * [fence] stops scanning and advertising, disconnects every link of the current generation, and from then on drops
 * its commands and events, so the runtime of the wiped identity can neither send nor receive. On iOS, [next] makes
 * a new generation for the graph built after the wipe; the platform radio's events are collected once (Blue Falcon's
 * flow allows one collector) and go to the current generation only.
 *
 * The platform radio is made on first use, as before: a launch over a newer database never makes one.
 */
internal class RadioSwitch(create: () -> BleRadio, private val scope: CoroutineScope) {

    private val platform = lazy {
        create().also { radio -> scope.launch { radio.events.collect { generation.value.deliver(it) } } }
    }
    private val generation = MutableStateFlow(Generation())

    /** What the graph gets as its [BleRadio]. */
    fun current(): BleRadio = generation.value

    /** Switches the current generation off for good. Safe to repeat. */
    fun fence() = generation.value.fence()

    /** The current generation is fenced and a new one takes its place. */
    fun next(): BleRadio {
        fence()
        return Generation().also { generation.value = it }
    }

    private inner class Generation : BleRadio {
        @Volatile
        private var fenced = false
        private val inbox = Channel<RadioEvent>(Channel.UNLIMITED)

        /** Links this generation opened or accepted and has not seen close: the ones a fence disconnects. */
        private val links = MutableStateFlow(emptySet<RadioDeviceRef>())

        override val events: Flow<RadioEvent> = flow {
            platform.value
            emitAll(inbox.receiveAsFlow())
        }

        fun deliver(event: RadioEvent) {
            if (fenced) return
            when (event) {
                is RadioEvent.CentralConnected -> links.update { it + event.ref }
                is RadioEvent.PeripheralReady -> links.update { it + event.ref }
                is RadioEvent.Disconnected -> links.update { it - event.ref }
                else -> Unit
            }
            inbox.trySend(event)
        }

        fun fence() {
            if (fenced) return
            fenced = true
            inbox.close()
            if (!platform.isInitialized()) return
            val radio = platform.value
            runCatching { radio.stopScan() }
            runCatching { radio.stopAdvertising() }
            links.value.forEach { runCatching { radio.disconnect(it) } }
            links.value = emptySet()
        }

        private inline fun command(block: BleRadio.() -> Unit) {
            if (!fenced) platform.value.block()
        }

        override fun startScan() = command { startScan() }
        override fun stopScan() = command { stopScan() }
        override fun startAdvertising() = command { startAdvertising() }
        override fun stopAdvertising() = command { stopAdvertising() }

        override fun connect(ref: RadioDeviceRef.Remote) = command {
            links.update { it + ref }
            connect(ref)
        }

        override fun disconnect(ref: RadioDeviceRef) = command { disconnect(ref) }

        override suspend fun write(ref: RadioDeviceRef, segment: ByteArray): WriteResult =
            if (fenced) WriteResult.Disconnected else platform.value.write(ref, segment)
    }
}
