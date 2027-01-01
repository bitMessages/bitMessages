package com.yet1other.bit.wipe

import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

/**
 * The one platform radio, handed to the graph as a generation that the emergency wipe can switch off (step 1 of
 * architecture §6.6). The stop of the mesh cannot do that: it closes links in turn and does not say when the radio is
 * silent, so it only comes after ([MeshSwitch]).
 *
 * [fence] stops scanning and advertising, disconnects every link of the current generation, and from then on drops its
 * commands and events, so the runtime of the wiped identity can neither send nor receive. On iOS, [next] makes a new
 * generation for the graph built after the wipe; the platform radio's events are collected once (Blue Falcon's flow
 * allows one collector) and go to the current generation only. The state of the adapter is the one thing a new
 * generation takes over: the platform radio says it only when it changes, and until it hears "on" the mesh neither
 * scans nor advertises. So its newest [RadioEvent.AdapterChanged] is the first event of the new generation.
 *
 * The platform radio is made on first use: a launch over a newer database makes none. iOS needs it earlier ([prepare]).
 */
internal class RadioSwitch(create: () -> BleRadio, private val scope: CoroutineScope) {

    private val platform = lazy {
        create().also { radio -> scope.launch { radio.events.collect(::forward) } }
    }

    /**
     * The current generation and what the platform radio last said of the adapter, in one value, so that no old state
     * follows a newer one into a generation without a lock between the collector and [next]. The one collector records
     * a state and gets, in the same step, the generation it goes to. [next] fills the new generation before anybody
     * else can see it, and publishes it only if no other state was recorded meanwhile; otherwise it starts again. So
     * what the collector hands to a new generation comes after the state it was filled with.
     */
    private val radio = MutableStateFlow(Radio(Generation(), adapter = null))

    /** What the graph gets as its [BleRadio]. */
    fun current(): BleRadio = radio.value.generation

    private fun forward(event: RadioEvent) {
        val now =
            if (event is RadioEvent.AdapterChanged) radio.updateAndGet { it.copy(adapter = event) } else radio.value
        now.generation.deliver(event)
    }

    /**
     * Makes the platform radio now, for a launch by iOS: it hands a scan and a server that it kept for us only to a
     * radio made during the launch (ADR-059). A scan it hands back runs at once; the server needs a start, so
     * [advertise] says that iOS kept one. Call it only once Bluetooth is allowed.
     *
     * Nobody may have asked for them any more: there may be no identity, no graph, or the mesh is off. So what the
     * graph did not ask for within [UNASKED_MS] is switched off. A graph that asks later starts it as always.
     */
    fun prepare(advertise: Boolean) {
        val now = radio.value.generation
        platform.value
        if (advertise) now.advertiseUnasked()
        scope.launch {
            delay(UNASKED_MS)
            now.stopUnasked()
        }
    }

    /** Switches the current generation off for good. Safe to repeat. */
    fun fence() = radio.value.generation.fence()

    /** The current generation is fenced and a new one takes its place. */
    fun next(): BleRadio {
        fence()
        while (true) {
            val before = radio.value
            val fresh = Generation()
            before.adapter?.let(fresh::deliver)
            if (radio.compareAndSet(before, Radio(fresh, before.adapter))) return fresh
        }
    }

    private data class Radio(val generation: Generation, val adapter: RadioEvent.AdapterChanged?)

    private inner class Generation : BleRadio {
        @Volatile private var fenced = false
        private val inbox = Channel<RadioEvent>(Channel.UNLIMITED)

        /** What the graph asked for last; [prepare]'s own start does not count. */
        @Volatile private var wantsScan = false
        @Volatile private var wantsAdvertising = false

        /** Links this generation opened or accepted and has not seen close: the ones a fence disconnects. */
        private val links = MutableStateFlow(emptySet<RadioDeviceRef>())

        override val events: Flow<RadioEvent> = flow {
            platform.value
            // An event the old runtime had already taken from the inbox when the fence came is not handed over either.
            emitAll(inbox.receiveAsFlow().filter { !fenced })
        }

        fun deliver(event: RadioEvent) {
            if (fenced) return
            val opened =
                when (event) {
                    is RadioEvent.CentralConnected -> event.ref
                    is RadioEvent.PeripheralReady -> event.ref
                    else -> null
                }
            when {
                opened != null -> links.update { it + opened }
                event is RadioEvent.Disconnected -> links.update { it - event.ref }
            }
            // A link that opened while the fence ran, after it had disconnected the ones it knew: closed here.
            if (opened != null && fenced) runCatching { platform.value.disconnect(opened) }
            inbox.trySend(event)
        }

        fun fence() {
            if (fenced) return
            fenced = true
            // cancel, not close: the events already buffered for the old runtime are dropped, not handed over.
            inbox.cancel()
            if (!platform.isInitialized()) return
            val radio = platform.value
            runCatching { radio.stopScan() }
            runCatching { radio.stopAdvertising() }
            links.getAndUpdate { emptySet() }.forEach { runCatching { radio.disconnect(it) } }
        }

        /**
         * Runs [act] unless the generation is fenced, then [undo] if the fence came while [act] ran (another thread can
         * fence between the check and the act): a scan, an advert or a link that a racing command started does not
         * outlive the fence (review of PR 13, finding 2).
         */
        private inline fun command(act: BleRadio.() -> Unit, undo: BleRadio.() -> Unit = {}) {
            if (fenced) return
            val radio = platform.value
            radio.act()
            if (fenced) runCatching { radio.undo() }
        }

        fun advertiseUnasked() = command(act = { startAdvertising() }, undo = { stopAdvertising() })

        /** A start that the graph asks for just now may come before the stop here, so it is done once more. */
        fun stopUnasked() {
            if (!wantsScan) {
                command(act = { stopScan() })
                if (wantsScan) startScan()
            }
            if (!wantsAdvertising) {
                command(act = { stopAdvertising() })
                if (wantsAdvertising) startAdvertising()
            }
        }

        override fun startScan() {
            wantsScan = true
            command(act = { startScan() }, undo = { stopScan() })
        }

        override fun stopScan() {
            wantsScan = false
            command(act = { stopScan() })
        }

        override fun startAdvertising() {
            wantsAdvertising = true
            command(act = { startAdvertising() }, undo = { stopAdvertising() })
        }

        override fun stopAdvertising() {
            wantsAdvertising = false
            command(act = { stopAdvertising() })
        }

        override fun connect(ref: RadioDeviceRef.Remote) {
            // Tracked before the act, so a fence that runs during it disconnects the link too.
            if (!fenced) links.update { it + ref }
            command(act = { connect(ref) }, undo = { disconnect(ref) })
        }

        override fun disconnect(ref: RadioDeviceRef) = command(act = { disconnect(ref) })

        /** A write that passed the check just before a fence sends at most one segment, on a link the fence closes. */
        override suspend fun write(ref: RadioDeviceRef, segment: ByteArray): WriteResult =
            if (fenced) WriteResult.Disconnected else platform.value.write(ref, segment)
    }

    private companion object {
        /** iOS gives an app that it woke about 10 s, and a launch asks for the radio within a second or two. */
        const val UNASKED_MS = 8_000L
    }
}
