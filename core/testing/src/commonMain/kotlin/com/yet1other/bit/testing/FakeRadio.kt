package com.yet1other.bit.testing

import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * What the air does to each GATT write (architecture §10.1). [maxSegment] is the ATT payload both sides get. With a
 * [maxSegment] above the frame size, one write is one frame, so loss, duplicates and reorder hit whole frames (mesh
 * packets).
 */
data class Impairment(
    val loss: Double = 0.0,
    val duplicate: Double = 0.0,
    val reorder: Double = 0.0,
    val delayMs: IntRange = 5..40,
    val maxSegment: Int = 182,
    /** Time one write takes (one connection event); larger = a slower link. */
    val writeDelayMs: Long = 8,
    /** False = like an iOS peripheral: it is not told when a central's connection drops. */
    val peripheralToldOfDisconnect: Boolean = true,
)

/**
 * The simulated air of the fake radios: which radios are in range, the open GATT connections between them, and the
 * [impairment] every write goes through. Runs on [scope] (a test scope: virtual time). Seeded.
 */
class SimAir(private val scope: CoroutineScope, seed: Long, private val now: () -> Long) {
    private val random = Random(seed)
    private val radios = LinkedHashMap<String, FakeRadio>()
    private val outOfRange = HashSet<Set<String>>()
    private val connections = ArrayList<Connection>()
    private var nextSession = 1

    var impairment = Impairment()

    /** Writes lost, duplicated and delivered (for test assertions). */
    var lostWrites = 0L
        private set

    var duplicatedWrites = 0L
        private set

    internal class Connection(val central: FakeRadio, val peripheral: FakeRadio, val sessionId: String) {
        var open = true

        /** GATT keeps order per direction: the virtual time the last in-order write of each side arrives. */
        var lastArrivalFromCentral = 0L
        var lastArrivalFromPeripheral = 0L
    }

    /** A radio named [name]; a second radio with the same name replaces the first (a restarted app). */
    fun radio(name: String): FakeRadio {
        radios[name]?.let { old ->
            dropAll(old)
            old.retire()
        }
        return FakeRadio(name, this, scope).also { radios[name] = it }
    }

    fun setInRange(a: String, b: String, inRange: Boolean) {
        val pair = setOf(a, b)
        if (inRange) outOfRange -= pair
        else {
            outOfRange += pair
            connections.filter { it.open && setOf(it.central.name, it.peripheral.name) == pair }.forEach(::close)
        }
    }

    /** Drops every open connection between [a] and [b] (a link loss in the middle of a send). */
    fun dropLinks(a: String, b: String) {
        connections.filter { it.open && setOf(it.central.name, it.peripheral.name) == setOf(a, b) }.forEach(::close)
    }

    fun openConnections(): Int = connections.count { it.open }

    /** The app on [name] dies: the OS closes its GATT connections and its radio says nothing more. */
    fun crash(name: String) {
        val radio = radios.remove(name) ?: return
        dropAll(radio)
        radio.retire()
    }

    internal fun inRange(a: FakeRadio, b: FakeRadio) =
        a !== b && setOf(a.name, b.name) !in outOfRange && a.adapterOn && b.adapterOn

    internal fun visibleTo(scanner: FakeRadio): List<FakeRadio> =
        radios.values.filter { it.advertising && inRange(scanner, it) }

    internal fun connect(central: FakeRadio, targetName: String): Connection? {
        val target = radios[targetName]?.takeIf { it.advertising && inRange(central, it) } ?: return null
        return Connection(central, target, "s${nextSession++}").also { connections += it }
    }

    internal fun connectionFor(radio: FakeRadio, ref: RadioDeviceRef): Connection? = connections.firstOrNull { c ->
        c.open &&
            when (ref) {
                is RadioDeviceRef.Remote -> c.central === radio && c.peripheral.name == ref.id
                is RadioDeviceRef.Session -> c.peripheral === radio && c.sessionId == ref.id
            }
    }

    internal fun close(connection: Connection) {
        if (!connection.open) return
        connection.open = false
        connection.central.deliver(RadioEvent.Disconnected(RadioDeviceRef.Remote(connection.peripheral.name)))
        if (impairment.peripheralToldOfDisconnect) {
            connection.peripheral.deliver(RadioEvent.Disconnected(RadioDeviceRef.Session(connection.sessionId)))
        }
    }

    internal fun dropAll(radio: FakeRadio) {
        connections.filter { it.open && (it.central === radio || it.peripheral === radio) }.forEach(::close)
    }

    /** One write from [from] over [connection]; the far side sees it after the impairment. */
    internal fun carry(from: FakeRadio, connection: Connection, segment: ByteArray) {
        val (to, ref) =
            if (from === connection.central) {
                connection.peripheral to RadioDeviceRef.Session(connection.sessionId)
            } else {
                connection.central to RadioDeviceRef.Remote(connection.peripheral.name)
            }
        val imp = impairment
        if (random.nextDouble() < imp.loss) {
            lostWrites++
            return
        }
        val copies = if (random.nextDouble() < imp.duplicate) 2.also { duplicatedWrites++ } else 1
        val fromCentral = from === connection.central
        repeat(copies) {
            val delayMs = imp.delayMs.random(random).toLong()
            val arrival =
                if (random.nextDouble() < imp.reorder) {
                    // Held back on the air: later writes overtake it (they do not wait for it).
                    now() + delayMs + imp.delayMs.last * 3L
                } else {
                    val last =
                        if (fromCentral) connection.lastArrivalFromCentral else connection.lastArrivalFromPeripheral
                    maxOf(now() + delayMs, last).also {
                        if (fromCentral) connection.lastArrivalFromCentral = it
                        else connection.lastArrivalFromPeripheral = it
                    }
                }
            scope.launch {
                delay(arrival - now())
                if (connection.open) to.deliver(RadioEvent.SegmentReceived(ref, segment.copyOf()))
            }
        }
    }
}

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
