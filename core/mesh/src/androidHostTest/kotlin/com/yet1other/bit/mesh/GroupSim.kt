package com.yet1other.bit.mesh

import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.testing.FakeRadio
import com.yet1other.bit.testing.Impairment
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.link.DefaultLinkManager
import com.yet1other.bit.transport.link.LinkBudget
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import kotlin.math.hypot
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Where the phones stand. The members are phones 0 until `members`; the others only carry packets and announce.
 * [Field]: by chance on a strip that gets longer with the number of phones, so its ends are further apart than a packet
 * goes.
 */
internal enum class Place {
    Together,
    ThreeClusters,
    Field,
}

/** What the model of ADR-061 leaves open or a proposal changes. The defaults are the ADR's words. */
internal data class GroupRules(
    val ackMs: LongRange = 5_000L..15_000L,
    /** The pauses before a text goes again while a member in reach lacks it. The ADR says only "growing". */
    val repeatMs: List<Long> = listOf(20_000, 40_000, 80_000, 160_000, 300_000),
    /** What the relays may take of broadcasts, per neighbor. */
    val limits: RelayLimits = RelayLimits(),
    /** A member that gets a copy says again what it has: else a lost "what I have" makes the author repeat for ever. */
    val copyIsNews: Boolean = true,
    /**
     * Proposal: the repeat names who lacks the text (one bit per member, 7 B), and of those that have it only they
     * answer.
     */
    val repeatNames: Boolean = false,
    /**
     * Proposal: a member that hears from a neighbor with a session that this one has more asks it, not only when the
     * session is new.
     */
    val askNeighbor: Boolean = false,
)

internal data class GroupCase(
    val members: Int,
    val place: Place = Place.Together,
    val central: Int = 3,
    /** Half of the members are away until 10 min after the first text. */
    val halfAway: Boolean = false,
    /** Phones that are no members, next to it; two of them talk to each other. */
    val strangers: Int = 0,
    val groupTalks: Boolean = true,
    /** The Live area instead of a group: each text once, no "what I have", no repeat, no session. */
    val live: Boolean = false,
    val rules: GroupRules = GroupRules(),
    /** All links of a phone share the speed of one. */
    val oneLinkAtATime: Boolean = false,
    /** Texts, one each 10 s, before the burst. */
    val texts: Int = 30,
    val everyS: Int = 10,
)

/**
 * The traffic of a group (ADR-061) and none of its cryptography: packets of the right sizes and kinds over real
 * routers, relays with their limits and link managers on the simulated air. A GROUP_MESSAGE goes as a LIVE_MESSAGE of
 * the same size: a relay is to treat both alike (signature against the sender's announce, the sender's share of
 * broadcasts), so production code needs no change. Contents travel beside the bytes, in [contents].
 *
 * The air: 5 kB/s on each link and direction (as in [RelayedPartsSimTest]), 2 % of the frames are lost, a link drops
 * every 30 s. A phone finds others in random order and takes at most [MAX_INCOMING] connections.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class GroupSim(private val test: TestScope, private val case: GroupCase, seed: Long) {
    private val random = Random(seed)
    private val air = SimAir(test.backgroundScope, seed) { test.currentTime }
    private val incoming = HashMap<String, Int>()
    private val contents = HashMap<String, Any>()
    private val now
        get() = test.currentTime

    private class Text(val author: Int, val counter: Int, val sentAt: Long, val inReach: Set<Int>) {
        val gotAt = HashMap<Int, Long>()
        val knownAt = HashMap<Int, Long>()
        var repeats = 0
        var nextAt = 0L
    }

    private class Again(val text: Text, val lack: Set<Int>)

    private class Have(val from: Int, val upTo: Map<Int, Int>)

    private sealed interface Direct {
        val from: Int
    }

    private class Shake(override val from: Int, val step: Int) : Direct

    private class Inventory(override val from: Int, val upTo: Map<Int, Int>, val asks: Boolean) : Direct

    private class Missing(override val from: Int, val text: Text) : Direct

    private class Key(override val from: Int) : Direct

    private class KeyAck(override val from: Int) : Direct

    private class Private(override val from: Int, val id: Int) : Direct

    private class PrivateAck(override val from: Int, val id: Int) : Direct

    private val texts = ArrayList<Text>()
    private val relays = if (case.place == Place.ThreeClusters) 2 else 0
    private val size = case.members + relays + case.strangers
    private val at = List(size) { random.nextDouble() * size / FIELD_DENSITY to random.nextDouble() }
    private val phones: List<Phone>

    init {
        air.impairment = Impairment(loss = 0.02, delayMs = 10..40, maxSegment = 2_048, writeDelayMs = 0)
        for (a in 0 until size) for (b in 0 until a) if (!near(a, b)) air.setInRange("$a", "$b", false)
        phones = List(size) { Phone(it) }
    }

    /**
     * Clusters 0, 1 and 2; the relays stand between two of them. Strangers are in the clusters too; with ten, the two
     * that talk are at the two ends.
     */
    private fun near(a: Int, b: Int): Boolean {
        if (case.place == Place.Together) return true
        if (case.place == Place.Field)
            return hypot(at[a].first - at[b].first, at[a].second - at[b].second) < FIELD_RANGE
        fun at(phone: Int) =
            when {
                phone < case.members -> 2 * (phone % 3)
                phone < case.members + relays -> 2 * (phone - case.members) + 1
                else -> 2 * ((phone - case.members - relays) % 3)
            }
        return kotlin.math.abs(at(a) - at(b)) <= 1
    }

    private inner class CrowdRadio(private val radio: FakeRadio, private val index: Int) : BleRadio by radio {
        private val failed = Channel<RadioEvent>(Channel.UNLIMITED)
        private val oneAtATime = Mutex()
        override val events: Flow<RadioEvent> =
            merge(
                radio.events
                    .onEach { event ->
                        if (event is RadioEvent.PeripheralReady) incoming["$index"] = (incoming["$index"] ?: 0) + 1
                        if (event is RadioEvent.Disconnected && event.ref is RadioDeviceRef.Session)
                            incoming["$index"] = (incoming["$index"] ?: 1) - 1
                    }
                    .filter { it !is RadioEvent.Discovered || random.nextInt(size) < 4 },
                failed.receiveAsFlow(),
            )

        override fun connect(ref: RadioDeviceRef.Remote) {
            if ((incoming[ref.id] ?: 0) < MAX_INCOMING) radio.connect(ref)
            else failed.trySend(RadioEvent.GattFailed(ref, "full"))
        }

        /** Bytes this phone wrote on all its links. */
        var written = 0L
            private set

        override suspend fun write(ref: RadioDeviceRef, segment: ByteArray): WriteResult {
            written += segment.size
            if (case.oneLinkAtATime) oneAtATime.withLock { delay(segment.size * 1_000L / BYTES_PER_S) }
            else delay(segment.size * 1_000L / BYTES_PER_S)
            return radio.write(ref, segment)
        }
    }

    private object QuickCrypto : PacketVerifier {
        override fun verify(signingKey: ByteArray, signed: ByteArray, signature: ByteArray) =
            signature[0] == signingKey[4]

        override fun peerIdOf(noiseStaticKey: ByteArray, signingKey: ByteArray) =
            FakeCrypto.peerIdOf(noiseStaticKey, signingKey)

        override fun digest(bytes: ByteArray) = FakeCrypto.digest(bytes)
    }

    private object OpenGate : AnnounceGate {
        override fun accept(sender: PeerId, noiseStaticKey: ByteArray, signingKey: ByteArray) = true

        override fun hasSession(peer: PeerId) = false

        override fun isKnownPeer(peer: PeerId) = false
    }

    private inner class Phone(val index: Int) {
        val identity = FakeIdentity(1_000 + index)
        val id = identity.self
        val member = index < case.members
        private val bytes = RandomBytes { random.nextBytes(it) }
        val radio = air.radio("$index")
        val crowdRadio = CrowdRadio(radio, index)
        val links =
            DefaultLinkManager(
                id,
                crowdRadio,
                test.backgroundScope,
                { now },
                bytes,
                budget = LinkBudget(central = case.central),
            )
        val router =
            DefaultMeshRouter(
                id,
                links,
                test.backgroundScope,
                { now },
                { WALL + now },
                bytes,
                object : PacketSigner {
                    override val self = id

                    override fun sign(bytes: ByteArray) = ByteArray(64) { identity.signingKey[4] }
                },
                QuickCrypto,
                OpenGate,
                relayLimits = case.rules.limits,
            )
        val directory = MeshPeerDirectory(router, test.backgroundScope, { now }, { WALL + now })
        private var announces = 0L

        /** Per author the counters this member has. */
        val has = HashMap<Int, HashSet<Int>>()
        private val held = ArrayList<Text>()
        val own = ArrayList<Text>()
        private var ackDue = false
        private val answers = HashMap<Pair<Int, String>, CompletableDeferred<Unit>>()
        private val sessions = HashSet<Int>()
        private var known = emptySet<Int>()
        val privateGotAt = HashMap<Int, Long>()
        var keyAt: Long? = null

        fun upTo() =
            has.mapValues { (_, counters) -> generateSequence(1) { it + 1 }.first { it !in counters } - 1 }
                .filterValues { it > 0 }

        fun start() {
            links.start()
            test.backgroundScope.launch {
                router.broadcasts.collect {
                    if (it is ReceivedBroadcast.LiveReceived && member)
                        onGroup(contents.getValue(it.message.messageId.toHex()))
                }
            }
            test.backgroundScope.launch {
                router.received.collect {
                    if (it.type == PacketType.NoiseTransport) router.ackOpened(it, 1)
                    onDirect(contents.getValue("d" + it.payload.readLongAt(0)) as Direct)
                }
            }
            test.backgroundScope.launch {
                delay(random.nextLong(AnnounceTiming.ANNOUNCE_INTERVAL_MS))
                while (true) {
                    router.broadcast(announce())
                    delay(AnnounceTiming.ANNOUNCE_INTERVAL_MS)
                }
            }
            test.backgroundScope.launch {
                var before = emptySet<LinkId>()
                router.neighborLinks.collect { all ->
                    // In place of the session layer: every link is bound as soon as it is Ready.
                    router.setBound(all)
                    for ((peer, link) in all) if (link !in before) {
                        router.setAnnounce(announce())
                        router.announceOn(link)
                        val other = byId.getValue(peer)
                        // A new link: a new session, and what each of the two has.
                        if (case.groupTalks && !case.live && member && other < case.members && index < other)
                            test.backgroundScope.launch { sync(other) }
                    }
                    before = all.values.toSet()
                }
            }
            if (member && !case.live) test.backgroundScope.launch { repeats() }
        }

        private fun announce() = Announce("phone $index", identity.noiseStaticKey, identity.signingKey, ++announces)

        // --- broadcasts ------------------------------------------------------------------------------------

        /** A group packet with [content] bytes inside, padded to 256, 512 or 1 024 B on the wire. */
        private fun broadcast(what: Any, content: Int) {
            val id = bytes.next(16)
            contents[id.toHex()] = what
            val total = listOf(256, 512).first { it >= content + OUTSIDE }
            router.broadcast(LiveMessage(id, "x".repeat(total - HEADER_AND_SIGNATURE - LIVE_FIELDS), null))
        }

        fun say() {
            val text = Text(index, own.size + 1, now, reach(index))
            texts += text
            own += text
            held += text
            has.getOrPut(index) { HashSet() } += text.counter
            text.nextAt = now + case.rules.repeatMs.first()
            broadcast(text, TEXT_BYTES)
        }

        private fun onGroup(what: Any) {
            when (what) {
                is Text -> if (what.author != index && take(what) && !case.live) ackLater()
                is Again ->
                    if (what.text.author != index && (take(what.text) || case.rules.copyIsNews && index in what.lack))
                        ackLater()
                is Have -> {
                    if (case.rules.askNeighbor && what.from in sessions && hasMore(what)) askLater(what)
                    what.upTo[index]?.let { upTo ->
                        own.filter { it.counter <= upTo }.forEach { it.knownAt.getOrPut(what.from) { now } }
                    }
                }
            }
        }

        private fun take(text: Text): Boolean {
            if (!has.getOrPut(text.author) { HashSet() }.add(text.counter)) return false
            held += text
            text.gotAt[index] = now
            return true
        }

        private var asking = false

        private fun hasMore(other: Have) =
            upTo().let { mine ->
                other.upTo.any { (author, counter) -> author != index && counter > (mine[author] ?: 0) }
            }

        /** After the broadcasts on their way had their time. */
        private fun askLater(other: Have) {
            if (asking) return
            asking = true
            test.backgroundScope.launch {
                delay(random.nextLong(3_000, 5_000))
                if (hasMore(other) && phones[other.from].id in router.neighbors.value)
                    inventory(other.from, asks = true)
                delay(5_000)
                asking = false
            }
        }

        private fun ackLater() {
            if (ackDue) return
            ackDue = true
            test.backgroundScope.launch {
                delay(random.nextLong(case.rules.ackMs.first, case.rules.ackMs.last + 1))
                ackDue = false
                val upTo = upTo()
                acks++
                broadcast(Have(index, upTo), 5 * upTo.size)
            }
        }

        /** One text a second at most. */
        private suspend fun repeats() {
            while (true) {
                delay(1_000)
                val reachable =
                    directory.reachability.value
                        .filterValues { it.isReachable }
                        .keys
                        .mapNotNull { byId[it] }
                        .filter { it < case.members }
                        .toSet()
                val back = reachable - known
                known = reachable
                for (text in own) if (
                    back.any { it !in text.knownAt } && now - text.sentAt > case.rules.repeatMs.first()
                ) {
                    text.repeats = 0
                    text.nextAt = minOf(text.nextAt, now + random.nextLong(2_000, 5_000))
                }
                val due =
                    own.firstOrNull { text ->
                        now >= text.nextAt && reachable.any { it != index && it !in text.knownAt }
                    } ?: continue
                due.repeats++
                due.nextAt = now + case.rules.repeatMs[minOf(due.repeats, case.rules.repeatMs.lastIndex)]
                repeated++
                broadcast(
                    Again(due, if (case.rules.repeatNames) reachable - due.knownAt.keys else reachable),
                    TEXT_BYTES,
                )
            }
        }

        // --- directed ---------------------------------------------------------------------------------------

        private fun direct(to: Int, what: Direct, size: Int): Boolean {
            val key = bytes.next(8)
            contents["d" + key.readLongAt(0)] = what
            val type = if (what is Shake) PacketType.NoiseHandshake else PacketType.NoiseTransport
            return router.sendDirected(phones[to].id, type, key + ByteArray(size - key.size)) is MeshSendResult.Sent
        }

        /**
         * Sends until [answer] comes: again after 1 s when the router refuses, else after [timeoutMs], as the Outbox
         * does.
         */
        private suspend fun insist(to: Int, what: Direct, size: Int, answer: String, timeoutMs: Long) {
            val done = answers.getOrPut(to to answer) { CompletableDeferred() }
            while (!done.isCompleted) {
                val sent = direct(to, what, size)
                withTimeoutOrNull(if (sent) timeoutMs + random.nextLong(1_000) else 1_000) { done.await() }
            }
            answers.remove(to to answer)
        }

        private fun answered(by: Int, what: String) {
            answers[by to what]?.complete(Unit)
        }

        private suspend fun session(to: Int) {
            insist(to, Shake(index, 1), 60, "shake", HANDSHAKE_AGAIN_MS)
            direct(to, Shake(index, 3), 220)
            sessions += to
        }

        private suspend fun sync(other: Int) {
            withTimeoutOrNull(60_000) {
                session(other)
                delay(200)
                inventory(other)
            }
        }

        private fun inventory(to: Int, asks: Boolean = false) =
            upTo().let { direct(to, Inventory(index, it, asks), if (it.size * 5 < 200) 218 else 474) }

        private suspend fun onDirect(what: Direct) {
            when (what) {
                is Shake ->
                    when (what.step) {
                        1 -> direct(what.from, Shake(index, 2), 250)
                        2 -> answered(what.from, "shake")
                        else -> sessions += what.from
                    }
                is Inventory -> {
                    if (index > what.from && !what.asks) inventory(what.from)
                    val missing = held.filter { it.counter > (what.upTo[it.author] ?: 0) }
                    test.backgroundScope.launch {
                        for (text in missing) if (what.from !in text.gotAt && text.author != what.from) {
                            synced++
                            direct(what.from, Missing(index, text), 560)
                            delay(100)
                        }
                    }
                }
                is Missing -> if (take(what.text)) ackLater()
                is Key -> {
                    if (keyAt == null) keyAt = now
                    direct(what.from, KeyAck(index), 218)
                }
                is KeyAck -> answered(what.from, "key")
                is Private -> {
                    privateGotAt.getOrPut(what.id) { now }
                    direct(what.from, PrivateAck(index, what.id), 218)
                }
                is PrivateAck -> answered(what.from, "private ${what.id}")
            }
        }

        /** A new epoch: a session with each member and the key in it, padded to 1 024 B, until each has acked. */
        fun newEpoch(to: Collection<Int>) = to.forEach { member ->
            test.backgroundScope.launch {
                if (member !in sessions) session(member)
                insist(member, Key(index), 900, "key", ACK_AGAIN_MS)
            }
        }

        fun tell(to: Int, id: Int) {
            test.backgroundScope.launch { insist(to, Private(index, id), 218, "private $id", ACK_AGAIN_MS) }
        }
    }

    private class Told(val to: Int, val at: Long, val relays: Int?)

    private val byId = phones.associate { it.id to it.index }
    private var repeated = 0
    private var synced = 0
    private var acks = 0

    /** The members that [from] has a way of links to. */
    private fun reach(from: Int): Set<Int> = linked(from).filterTo(HashSet()) { it < case.members && it != from }

    private fun linked(from: Int): Set<Int> = ways(from).keys

    /** Everybody with a way of links from [from], and the relays on the shortest one; -1 for itself. */
    private fun ways(from: Int): Map<Int, Int> {
        val seen = hashMapOf(from to -1)
        val todo = ArrayDeque(listOf(from))
        while (todo.isNotEmpty()) {
            val next = todo.removeFirst()
            for (peer in phones[next].router.neighbors.value) byId.getValue(peer).let {
                if (it !in seen) {
                    seen[it] = seen.getValue(next) + 1
                    todo += it
                }
            }
        }
        return seen
    }

    private fun run(ms: Long) = test.advanceTimeBy(ms)

    fun run(): GroupResult {
        phones.forEach { it.start() }
        val away = if (case.halfAway) (0 until case.members).filter { it % 2 == 1 } else emptyList()
        away.forEach { phones[it].radio.setAdapter(false) }
        test.backgroundScope.launch {
            while (true) {
                delay(30_000)
                val one = phones.random(random)
                one.router.neighbors.value.randomOrNull(random)?.let {
                    air.dropLinks("${one.index}", "${byId.getValue(it)}")
                }
            }
        }
        run(90_000)
        val present = (0 until case.members) - away.toSet()

        // Two strangers write to each other all the while, one text in 10 s each way.
        val told = ArrayList<Told>()
        val (one, other) = size - 1 to size - 2
        if (case.strangers > 0)
            test.backgroundScope.launch {
                while (true) {
                    delay(5_000)
                    val from = if (told.size % 2 == 0) one else other
                    val to = if (from == one) other else one
                    phones[from].tell(to, told.size)
                    told += Told(to, now, ways(from)[to])
                }
            }

        val load = Load()
        val start = now
        if (case.groupTalks) {
            repeat(case.texts) { load.step(case.everyS) { phones[present.random(random)].say() } }
            val five = present.shuffled(random).take(5)
            repeat(10) { load.step(1) { phones[five[it % five.size]].say() } }
            load.step(120) {}
        } else load.step(case.texts * case.everyS + 130) {}
        val endOfTexts = now
        // How much of the way of links the directory shows, and the air: the broadcasts of an area do not change when
        // it is over.
        val shown =
            phones.sumOf { p -> p.directory.reachability.value.values.count { it.isReachable } } to
                phones.indices.sumOf { linked(it).size - 1 }
        val written = texts.toList()
        val pairs = written.flatMap { text -> present.filter { it != text.author }.map { text to it } }
        val inReach = pairs.filter { (text, member) -> member in text.inReach }
        val arrived = pairs.mapNotNull { (text, member) -> text.gotAt[member]?.minus(text.sentAt) }
        val inReachArrived = inReach.count { (text, member) -> member in text.gotAt }
        val knows = written.flatMap { text -> text.gotAt.keys.mapNotNull { text.knownAt[it]?.minus(text.sentAt) } }
        val unknown = written.sumOf { text -> text.gotAt.keys.count { it !in text.knownAt } }
        val quietRefused = refused()

        var back = emptyList<Long>()
        var missingAfterReturn = 0
        if (away.isNotEmpty()) {
            run((start + 600_000 - now).coerceAtLeast(0))
            val returned = now
            away.forEach { phones[it].radio.setAdapter(true) }
            load.step(600) {}
            back = away.mapNotNull { member ->
                written.maxOf { it.gotAt[member] ?: Long.MAX_VALUE }.takeIf { it != Long.MAX_VALUE }?.minus(returned)
            }
            missingAfterReturn = away.size - back.size
        }

        val epochAt = now
        var keys = emptyList<Long>()
        var noKey = 0
        if (case.groupTalks && !case.live) {
            val to = reach(0)
            phones[0].newEpoch(to)
            run(300_000)
            keys = to.mapNotNull { phones[it].keyAt?.minus(epochAt) }
            noKey = to.size - keys.size
        }
        run(30_000)
        fun private(during: LongRange) =
            told
                .withIndex()
                .filter { it.value.at in during }
                .map { (id, text) -> PrivateText(text.relays, phones[text.to].privateGotAt[id]?.minus(text.at)) }
        return GroupResult(
            all = arrived.size to pairs.size,
            reached = inReachArrived to inReach.size,
            arrival = arrived,
            knows = knows,
            notKnown = unknown,
            relayMean = load.mean(),
            relayPeak = load.peak,
            refused = quietRefused,
            repeats = repeated,
            acks = acks,
            synced = synced,
            back = back,
            notBack = missingAfterReturn,
            keys = keys,
            noKey = noKey,
            private = private(start until endOfTexts),
            privateInEpoch = private(epochAt until epochAt + 60_000),
            shown = shown,
            airMean = load.air.average(),
            airPeak = load.air.max(),
        )
    }

    private fun refused(): Map<String, Long> =
        phones
            .map { it.router.counters.value }
            .let { all ->
                mapOf(
                    "neighbor" to all.sumOf { it.broadcastNeighborLimitDrops },
                    "sender" to all.sumOf { it.broadcastSenderLimitDrops },
                    "queue" to all.sumOf { it.broadcastQueueDrops },
                    "ttl" to all.sumOf { it.broadcastTtlDrops },
                    "directed" to
                        all.sumOf { it.relayNeighborLimitDrops + it.relaySenderLimitDrops + it.relayQueueDrops },
                )
            }

    /** Packets passed on for others, per phone and 10 s. */
    private inner class Load {
        private val at = LongArray(size)
        private val sums = LongArray(size)
        private var seconds = 0
        private val writtenBefore = phones.map { it.crowdRadio.written }

        /** Bytes a second each phone wrote. */
        val air
            get() = phones.map { (it.crowdRadio.written - writtenBefore[it.index]) / 1_000.0 / maxOf(1, seconds) }

        var peak = 0.0
        private var since = 0

        init {
            for (i in 0 until size) at[i] = passed(i)
        }

        private fun passed(i: Int) = phones[i].router.counters.value.let { it.relayedBroadcasts + it.relayedPackets }

        fun step(s: Int, act: () -> Unit) {
            act()
            repeat(s) {
                run(1_000)
                seconds++
                if (++since == 10) {
                    since = 0
                    for (i in 0 until size) {
                        val now = passed(i)
                        peak = maxOf(peak, (now - at[i]) / 10.0)
                        sums[i] += now - at[i]
                        at[i] = now
                    }
                }
            }
        }

        fun mean() = sums.max() / maxOf(1, seconds).toDouble()
    }

    companion object {
        const val WALL = 1_800_000_000_000L
        const val BYTES_PER_S = 5_000
        const val MAX_INCOMING = 4

        /**
         * Phones on a piece of [Place.Field] as long as it is wide, and how far one hears, in that width: about 15 to
         * 25 phones.
         */
        const val FIELD_DENSITY = 12
        const val FIELD_RANGE = 0.9
        const val HANDSHAKE_AGAIN_MS = 20_000L
        const val ACK_AGAIN_MS = 35_000L
        const val HEADER_AND_SIGNATURE = 94

        /** Header and signature, group tag 8, epoch 4, sender 1, counter 4, AEAD tag 16. */
        const val OUTSIDE = HEADER_AND_SIGNATURE + 33

        /** The TLVs of a LIVE_MESSAGE around its text. */
        val LIVE_FIELDS = LiveMessage(ByteArray(16), "x", null).encode().size - 1
        const val TEXT_BYTES = 300
    }
}

/**
 * A text between two strangers: the relays on the shortest way when it was written, null without one, and how long it
 * took, null when it never came.
 */
internal class PrivateText(val relays: Int?, val tookMs: Long?) {
    /** A packet passes 7 relays at most. */
    val inReach
        get() = relays != null && relays <= 7
}

internal class GroupResult(
    /** Texts at members: arrived, of. [reached]: only those with a way of links to the author when it was sent. */
    val all: Pair<Int, Int>,
    val reached: Pair<Int, Int>,
    val arrival: List<Long>,
    val knows: List<Long>,
    val notKnown: Int,
    val relayMean: Double,
    val relayPeak: Double,
    val refused: Map<String, Long>,
    val repeats: Int,
    val acks: Int,
    val synced: Int,
    val back: List<Long>,
    val notBack: Int,
    val keys: List<Long>,
    val noKey: Int,
    val private: List<PrivateText>,
    val privateInEpoch: List<PrivateText>,
    /** Phones that the directories show in reach, of all with a way of links. */
    val shown: Pair<Int, Int>,
    /** kB/s written by a phone on all its links: the mean of all, and the busiest. */
    val airMean: Double,
    val airPeak: Double,
)

/** The [p]th of 100, in seconds. */
internal fun List<Long>.p(p: Int): Double = if (isEmpty()) -1.0 else sorted()[((size - 1) * p + 50) / 100] / 100 / 10.0

internal fun List<GroupResult>.report(): String {
    fun percent(of: (GroupResult) -> Pair<Int, Int>) =
        map(of).let { all ->
            all.sumOf { it.second }.let { n -> if (n == 0) 0.0 else all.sumOf { it.first } * 1000L / n / 10.0 }
        }
    fun mean(of: (GroupResult) -> Double) = (map(of).average() * 10).toLong() / 10.0
    fun times(of: (GroupResult) -> List<Long>) =
        flatMap(of).let { "${it.p(50)}/${it.p(95)}/${it.p(100)} s (${it.size})" }
    fun private(of: (GroupResult) -> List<PrivateText>) =
        flatMap(of).let { all ->
            val took = all.mapNotNull { it.tookMs }
            val (near, far) = all.partition { it.inReach }
            "${took.p(50)}/${took.p(95)} s, lost ${near.count { it.tookMs == null }} of ${near.size}, out of reach ${far.count { it.tookMs == null }} of ${far.size}"
        }
    return "all ${percent { it.all }} %, in reach ${percent { it.reached }} %, shown ${percent { it.shown }} %, air ${mean { it.airMean }} busiest ${mean { it.airPeak }} kB/s, arrival ${times { it.arrival }}, knows ${times { it.knows }} not ${sumOf { it.notKnown }}, " +
        "busiest relay mean ${mean { it.relayMean }}/s peak ${mean { it.relayPeak }}/s max ${maxOf { it.relayPeak }}, " +
        "refused ${first().refused.keys.associateWith { key -> mean { it.refused.getValue(key).toDouble() } }}, repeats ${mean { it.repeats.toDouble() }}, acks ${mean { it.acks.toDouble() }}, " +
        "synced ${mean { it.synced.toDouble() }}, back ${times { it.back }} not ${sumOf { it.notBack }}, epoch ${times { it.keys }} not ${sumOf { it.noKey }}, " +
        "private ${private { it.private }}, in epoch ${private { it.privateInEpoch }}"
}
