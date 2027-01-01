package com.yet1other.bit.mesh

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.mesh.live.LivePackets
import com.yet1other.bit.mesh.live.LiveVoiceRelay
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.BroadcastSeenSet
import com.yet1other.bit.mesh.wire.FragmentAssembler
import com.yet1other.bit.mesh.wire.FragmentPayload
import com.yet1other.bit.mesh.wire.Fragments
import com.yet1other.bit.mesh.wire.GroupMessage
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.mesh.wire.LiveVoice
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.mesh.wire.SeenSet
import com.yet1other.bit.mesh.wire.SignedBroadcast
import com.yet1other.bit.mesh.wire.TalkFrame
import com.yet1other.bit.transport.AnnounceRequest
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.HopAck
import com.yet1other.bit.transport.InboundFrame
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.SpeechSendResult
import com.yet1other.bit.transport.TrafficClass
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The router: directed packets and signed broadcasts, both relayed over hops ([Relay], [BroadcastRelay]).
 *
 * **[scope] must run one coroutine at a time** (a serial dispatcher, e.g. `Dispatchers.Default.limitedParallelism(1)`,
 * as `DefaultMessaging` gives it). Several coroutines in it touch the same plain maps: the inbound collector
 * (seen-sets, fragment assembler, announce cache, held messages), the link and ANNOUNCE_REQUEST collectors, the hold
 * timers and the hop-ack flushes. They are safe only because the scope serialises them. On a multi-threaded scope these
 * maps race: silent corruption on the JVM, a `ConcurrentModificationException` on Kotlin/Native (review 1.2, R6).
 * [sendDirected], [broadcast], [setAnnounce] and [announceOn] run on the caller's coroutine and touch only immutable
 * snapshots, the signer, a `MutableStateFlow` and the link manager's non-blocking send.
 */
class DefaultMeshRouter(
    private val self: PeerId,
    private val links: LinkManager,
    scope: CoroutineScope,
    private val clock: MonotonicClock,
    private val wall: WallClock,
    private val random: RandomBytes,
    /** Signs our broadcasts; null = this router cannot broadcast (M1, M2 wiring). */
    private val signer: PacketSigner? = null,
    /** Checks received broadcasts; null = every broadcast is dropped unverified. */
    private val verifier: PacketVerifier? = null,
    /** The protocol side's announce decision (ADR-033 §3); null = every broadcast is dropped unverified. */
    private val gate: AnnounceGate? = null,
    /** The dedup set of signed broadcasts; tests pass a small one. */
    private val broadcastSeen: BroadcastSeenSet =
        BroadcastSeenSet(oldestAcceptedMs = { wall.nowEpochMs() - MAX_SKEW_MS }),
    relayLimits: RelayLimits = RelayLimits(),
) : MeshRouter {

    init {
        require(signer == null || signer.self == self) { "the signer signs for another peer" }
    }

    private val packets = PacketMaker(self, wall, random, signer)
    private val seen = SeenSet()
    private val assembler = FragmentAssembler()
    private val receivedFlow = MutableSharedFlow<ReceivedPacket>(extraBufferCapacity = 64)
    private val broadcastFlow = MutableSharedFlow<ReceivedBroadcast>(extraBufferCapacity = 64)
    private val talkFlow =
        MutableSharedFlow<ReceivedTalkFrame>(
            extraBufferCapacity = SpeechPackets.WAITING,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    private val groupFlow = MutableSharedFlow<ReceivedGroupPacket>(extraBufferCapacity = GroupPackets.WAITING)

    /**
     * The accepted ANNOUNCE per sender, whose signing key checks its LIVE_MESSAGEs and GROUP_MESSAGEs: pinned
     * neighbours apart from a 256-sender LRU of others (ADR-033 §4). Confined to the router's coroutine.
     */
    private val announced = AnnounceCache()
    private val sequences = AnnounceSequences()

    /**
     * Live and group messages waiting for their sender's announce (ADR-033 §6), and their count. Router coroutine only.
     */
    private val held = LinkedHashMap<PeerId, MutableList<Held>>()
    private var heldCount = 0
    /**
     * (sender, link) pairs asked for an announce in the last [AnnounceTiming.UNKNOWN_SIGNER_HOLD_MS], in time order, at
     * most [MAX_ASKED]. Kept apart from [held] so a full hold still asks a new link once (review 1.2, S3).
     */
    private val asked = LinkedHashMap<Pair<PeerId, LinkId>, Long>()

    /** When we last answered an ANNOUNCE_REQUEST, per link (ADR-033 §7). Router coroutine only. */
    private val lastAnswer = HashMap<LinkId, Long>()

    /**
     * The packet of the last accepted announce per sender, to answer a neighbor that asks for it (ADR-033 §7): the
     * latest [MAX_KEPT_ANNOUNCES] senders. Router coroutine only.
     */
    private val announceFrames = LinkedHashMap<PeerId, KeptAnnounce>()

    /** Our current ANNOUNCE, set by messaging ([setAnnounce] or [broadcast] of an announce). Any thread. */
    private val currentAnnounce = MutableStateFlow<Announce?>(null)
    private val mutableCounters = MutableStateFlow(MeshCounters())

    /** Hop acks owed per link and epoch, flushed at [HOP_ACK_BATCH] ids or [HOP_ACK_DELAY_MS] after the first. */
    private val owedAcks = HashMap<Pair<LinkId, Int>, MutableList<Long>>()

    /** Packets for us that the session layer opened, with their epoch: a duplicate is acked the same way. */
    private val openedEpochs = LinkedHashMap<Long, Int>()
    private val scope = scope
    private val boundLinks = MutableStateFlow<Map<PeerId, LinkId>>(emptyMap())
    private val ownHandshakes = OwnShare(relayLimits.ownHandshakes, clock.nowMs())
    private val ownOther = OwnShare(relayLimits.ownOther, clock.nowMs())
    private val relay =
        Relay(
            self,
            links,
            scope,
            clock,
            relayLimits,
            bound = boundLinks::value,
            count = { change -> mutableCounters.update(change) },
            ackCustody = { link, id -> owe(link, id, Relay.CUSTODY_EPOCH) },
        )
    private val broadcastRelay =
        BroadcastRelay(self, links, scope, clock, random, relayLimits) { change -> mutableCounters.update(change) }
    private val liveVoice =
        if (signer == null || verifier == null) null
        else LiveVoiceRelay(self, links, scope, clock, packets, verifier) { change -> mutableCounters.update(change) }
    override val live: LivePackets = liveVoice ?: LivePackets.None

    private val writtenFlow = MutableSharedFlow<Long>(extraBufferCapacity = 1_024)
    override val written: Flow<Long> = writtenFlow.asSharedFlow()
    override val received: Flow<ReceivedPacket> = receivedFlow.asSharedFlow()
    override val broadcasts: Flow<ReceivedBroadcast> = broadcastFlow.asSharedFlow()
    override val groupPackets: Flow<ReceivedGroupPacket> = groupFlow.asSharedFlow()
    override val talkFrames: Flow<ReceivedTalkFrame> = talkFlow.asSharedFlow()
    override val hopAcks: Flow<HopAck> =
        links.hopAcks.onEach { ack ->
            count { copy(hopAcksReceived = hopAcksReceived + ack.packetIds.size) }
        }
    override val counters: StateFlow<MeshCounters> = mutableCounters.asStateFlow()
    private val mutableClockDrop = MutableStateFlow<Long?>(null)
    override val lastClockDropMs: StateFlow<Long?> = mutableClockDrop.asStateFlow()
    override val neighborLinks: StateFlow<Map<PeerId, LinkId>> =
        links.links
            .map { ready -> ready.values.associate { it.neighborHint to it.id } }
            .stateIn(scope, SharingStarted.Eagerly, emptyMap())
    override val neighbors: StateFlow<Set<PeerId>> =
        neighborLinks.map { it.keys }.stateIn(scope, SharingStarted.Eagerly, emptySet())

    init {
        scope.launch { links.inbound.collect { onFrame(it) } }
        scope.launch {
            // A link change re-evaluates the pinned announces. A neighbour whose link just went down was in range
            // until now, so its 24 h start here, and its broadcast entries move to the shared pool (review 1.2, S2).
            var before = emptySet<PeerId>()
            links.links.collect { ready ->
                val now = ready.values.mapTo(HashSet()) { it.neighborHint }
                val left = before - now
                announced.refresh(clock.nowMs(), ::inRange, wasInRange = left)
                broadcastSeen.leftRange(left.filterTo(HashSet()) { !hasOwnPool(it) })
                before = now
                lastAnswer.keys.retainAll(ready.keys)
                relay.onLinks(ready.values)
                broadcastRelay.onLinks(ready.values)
                liveVoice?.onLinks(ready)
            }
        }
        scope.launch { links.hopAcks.collect { relay.onHopAck(it) } }
        scope.launch { links.announceRequests.collect { onAnnounceRequest(it) } }
    }

    /**
     * Whose broadcasts go to the in-range pool of the seen-set: a Ready link, or a peer the user knows. A session alone
     * does not count: over relays a throwaway identity gets one with a single handshake.
     */
    private fun hasOwnPool(peer: PeerId): Boolean =
        links.links.value.values.any { it.neighborHint == peer } || isKnownPeer(peer)

    /** ADR-033 §4, for the announce cache: a Ready link to the peer, or a session with it. */
    private fun inRange(peer: PeerId): Boolean =
        links.links.value.values.any { it.neighborHint == peer } || gate?.hasSession(peer) == true

    override fun setBound(links: Map<PeerId, LinkId>) {
        boundLinks.value = links
    }

    override fun sendDirected(to: PeerId, type: PacketType, payload: ByteArray, padded: Boolean): MeshSendResult =
        sendDirected(to, type, payload, padded, via = null)

    override fun sendDirected(
        to: PeerId,
        type: PacketType,
        payload: ByteArray,
        padded: Boolean,
        via: LinkId?,
    ): MeshSendResult {
        val ready = links.links.value
        val all = if (via == null) route(ready, to, boundLinks.value) else listOfNotNull(ready[via])
        if (all.isEmpty()) return MeshSendResult.NoRoute
        val parts =
            if (Fragments.fitsOnePacket(payload.size, directed = true)) {
                listOf(packets.directed(to, type, payload, padded))
            } else {
                Fragments.split(packets.newId(), type, payload).map {
                    packets.directed(to, PacketType.Fragment, it.encode())
                }
            }
        val (own, relays) = all.partition { it.neighborHint == to }
        val share = if (type == PacketType.NoiseHandshake) ownHandshakes else ownOther
        // A text finds room beside a photo: large packets leave some of the share.
        val keep = if (Fragments.isLarge(parts.size)) RelayLimits.KEPT_FOR_SMALL else 0
        val shared = relays.isNotEmpty() && share.take(parts.size, clock.nowMs(), keep)
        if (relays.isNotEmpty() && !shared) {
            count { copy(ownFloodLimitDrops = ownFloodLimitDrops + 1) }
            // The share is of what goes to relays: the link that names the peer still gets the packet.
            if (own.isEmpty()) return MeshSendResult.Backpressure
        }
        // Encoded once for all links. `written` names a packet once, at its first write.
        val frames = parts.map { packet ->
            var reported = false
            OwnFrame(packet.packetId.value, PacketCodec.encode(packet)) {
                if (!reported) {
                    reported = true
                    writtenFlow.tryEmit(packet.packetId.value)
                }
            }
        }
        val results =
            (if (shared) own + relays else own).associate {
                val direct = it.neighborHint == to
                it.id to queueAll(it.id, frames, direct, awaitAck = direct && type != PacketType.NoiseHandshake)
            }
        val sentOn = results.filterValues { it == SendResult.Queued }.keys.toList()
        // No relay got it: the parts of a photo that find the queue full each second must not use up the share.
        if (shared && relays.none { it.id in sentOn }) share.giveBack(parts.size)
        return when {
            sentOn.isNotEmpty() -> MeshSendResult.Sent(parts.map { it.packetId }, sentOn.first(), sentOn)
            results.containsValue(SendResult.QueueFull) -> MeshSendResult.Backpressure
            else -> MeshSendResult.NoRoute
        }
    }

    private class OwnFrame(val id: Long, val bytes: ByteArray, val onWritten: () -> Unit)

    /**
     * Queues every one of [frames] on [link], or stops at the first that it refuses. With [awaitAck] the link is
     * watched for the hop ack of the last one (§8.1): fragments get theirs only once the last one arrived and the whole
     * packet opened (ADR-028). Not [direct]: our packet for another peer, in the link's [TrafficClass.Flooded] queue,
     * so it never delays one for the neighbor. Not for a handshake, which gets none, and not toward a relay: a healthy
     * one with nowhere to send the packet does not ack it. A large packet goes whole or not at all
     * ([LinkManager.sendWhole]).
     */
    private fun queueAll(link: LinkId, frames: List<OwnFrame>, direct: Boolean, awaitAck: Boolean): SendResult {
        if (Fragments.isLarge(frames.size)) {
            val result =
                links.sendWhole(link, frames.map { it.bytes }, frames.last().id.takeIf { awaitAck }) {
                    frames[it].onWritten()
                }
            if (result == SendResult.Queued) count { copy(packetsOut = packetsOut + frames.size) }
            return result
        }
        for (frame in frames) {
            val result =
                if (awaitAck && frame === frames.last()) {
                    links.sendAwaitingHopAck(link, frame.bytes, frame.id, frame.onWritten)
                } else {
                    links.send(
                        link,
                        Channel.Mesh,
                        frame.bytes,
                        if (direct) TrafficClass.Directed else TrafficClass.Flooded,
                        frame.onWritten,
                    )
                }
            if (result != SendResult.Queued) return result
            count { copy(packetsOut = packetsOut + 1) }
        }
        return SendResult.Queued
    }

    override fun broadcast(payload: SignedBroadcast): BroadcastResult {
        if (payload is Announce) setAnnounce(payload)
        return sendSigned(payload.type, links.links.value.keys) { payload.encode() }
    }

    override fun broadcastGroup(payload: (GroupStamp) -> GroupMessage): BroadcastResult =
        sendSigned(PacketType.GroupMessage, links.links.value.keys, padded = true) { payload(it).encode() }

    override fun sendTalkFrame(to: PeerId, frame: TalkFrame): SpeechSendResult {
        val link = boundLinks.value[to] ?: return SpeechSendResult.LinkGone
        val bytes = PacketCodec.encode(packets.directed(to, PacketType.TalkFrame, frame.encode()))
        return links.sendSpeech(link, frame.talkId, bytes)
    }

    override fun setAnnounce(announce: Announce) {
        checkNotNull(signer) { "this router was made without a PacketSigner" }
        verifier?.let { require(it.peerIdOf(announce.noiseStaticKey, announce.signingKey) == self) { "not our keys" } }
        currentAnnounce.value = announce
    }

    override fun announceOn(link: LinkId): BroadcastResult {
        val announce = checkNotNull(currentAnnounce.value) { "no announce set: call setAnnounce first" }
        return sendSigned(announce.type, listOf(link).filter { it in links.links.value }) { announce.encode() }
    }

    /** Signs what [payload] makes once and queues the packet on each of [targets] (Ready links). */
    private fun sendSigned(
        type: PacketType,
        targets: Collection<LinkId>,
        padded: Boolean = false,
        payload: (GroupStamp) -> ByteArray,
    ): BroadcastResult {
        checkNotNull(signer) { "this router was made without a PacketSigner" }
        if (targets.isEmpty()) return BroadcastResult.NoNeighbors
        val packet = packets.signed(type, padded, payload)
        val frame = PacketCodec.encode(packet)
        val queued = ArrayList<LinkId>(targets.size)
        var full = false
        for (link in targets) {
            when (links.send(link, Channel.Mesh, frame, TrafficClass.Broadcast)) {
                SendResult.Queued -> {
                    queued += link
                    count { copy(packetsOut = packetsOut + 1) }
                }
                SendResult.QueueFull -> full = true
                SendResult.LinkGone -> Unit
            }
        }
        return when {
            queued.isNotEmpty() -> BroadcastResult.Sent(packet.packetId, queued)
            full -> BroadcastResult.Backpressure
            else -> BroadcastResult.NoNeighbors
        }
    }

    private suspend fun onFrame(frame: InboundFrame) {
        if (frame.channel != Channel.Mesh) return
        val packet =
            when (val decoded = PacketCodec.decode(frame.bytes)) {
                is Decoded.Ok -> decoded.value
                is Decoded.Malformed -> {
                    if (decoded.reason == PacketCodec.VERSION_MISMATCH) count { copy(versionDrops = versionDrops + 1) }
                    else count { copy(malformedDrops = malformedDrops + 1) }
                    return
                }
            }
        if (abs(packet.timestampMs - wall.nowEpochMs()) > MAX_SKEW_MS) {
            count { copy(clockSkewDrops = clockSkewDrops + 1) }
            mutableClockDrop.value = clock.nowMs()
            return
        }
        val now = clock.nowMs()
        if (packet.recipient == null) {
            // The hops are not signed. Only the sender itself hands over a packet with 0; from anyone else it crossed
            // one
            // phone at least. Passed on as it is, a 0 would tell the next phone that we have a link to that sender.
            val direct = links.links.value[frame.link]?.neighborHint == packet.sender
            if (packet.hops > 0 || direct) onBroadcast(packet, frame.bytes, frame.link, now)
            else packet.withHops(1).let { onBroadcast(it, PacketCodec.encode(it), frame.link, now) }
            return
        }
        if (packet.type == PacketType.TalkFrame) return onTalkFrame(packet, frame.link)
        if (packet.type.code in BROADCAST_ONLY_TYPES) {
            // §5.5: these types are broadcast only. With a recipient they would skip every signature check and reach
            // `received` (review 1.2, finding 5).
            count { copy(malformedDrops = malformedDrops + 1) }
            return
        }
        if (packet.recipient != self) {
            relay.onPacket(packet, frame.bytes, frame.link)
            return
        }
        if (!seen.firstSeen(packet.sender, packet.packetId, now)) {
            count { copy(dedupDrops = dedupDrops + 1) }
            // The sender did not get our first hop ack, or it would not have sent this again.
            openedEpochs[packet.packetId.value]?.let { owe(frame.link, packet.packetId, it) }
            return
        }
        count { copy(packetsIn = packetsIn + 1) }
        val received =
            if (packet.type == PacketType.Fragment) {
                val fragment =
                    when (val f = FragmentPayload.decode(packet.payload)) {
                        is Decoded.Ok -> f.value
                        is Decoded.Malformed -> {
                            count { copy(malformedDrops = malformedDrops + 1) }
                            return
                        }
                    }
                val whole = assembler.add(packet, fragment, now)
                count { copy(fragmentTimeouts = assembler.timeouts) }
                whole ?: return
                ReceivedPacket(
                    whole.type,
                    whole.sender,
                    whole.packetId,
                    whole.hops,
                    frame.link,
                    whole.payload,
                    whole.timestampMs,
                    whole.parts,
                )
            } else {
                ReceivedPacket(
                    packet.type,
                    packet.sender,
                    packet.packetId,
                    packet.hops,
                    frame.link,
                    packet.payload,
                    packet.timestampMs,
                )
            }
        receivedFlow.emit(received)
    }

    /** For this phone, from the phone at the other end of this very link, or not at all. */
    private fun onTalkFrame(packet: MeshPacket, link: LinkId) {
        val frame = TalkFrame.of(packet)
        if (frame == null || packet.recipient != self || boundLinks.value[packet.sender] != link) {
            return count { copy(talkFrameDrops = talkFrameDrops + 1) }
        }
        talkFlow.tryEmit(ReceivedTalkFrame(packet.sender, frame))
    }

    /**
     * A broadcast (no recipient). Order: type, our own echo, dedup lookup, evicted-sender mark, room in the broadcast
     * seen-set (or someone to evict), signature, then the record ([BroadcastSeenSet]: kept 30 min, a budget per sender,
     * whole senders evicted only with a mark that keeps their replays out). The pair enters the seen-set, and anyone is
     * evicted for it, only once the packet verified, so a forged copy that arrives first (a relay that changed it)
     * cannot make the genuine packet with the same id a duplicate. A duplicate is dropped before any signature check.
     */
    private suspend fun onBroadcast(packet: MeshPacket, bytes: ByteArray, ingress: LinkId, now: Long) {
        if (packet.type !in SIGNED_TYPES) {
            // LEAVE and unknown types: their signature is not checked here, so they are not relayed either.
            count { copy(notForMeDrops = notForMeDrops + 1) }
            return
        }
        // The sound of a talk is not kept nor passed on as the others are: 17 of them come each second.
        if (LiveVoice.isSound(packet)) return liveVoice?.onSound(packet, bytes, ingress) ?: Unit
        if (packet.sender == self || broadcastSeen.contains(packet.sender, packet.packetId, now)) {
            broadcastRelay.onCopy(packet, bytes, ingress)
            liveVoice?.onStartCopy(packet, ingress)
            count { copy(broadcastDedupDrops = broadcastDedupDrops + 1) }
            return
        }
        if (broadcastSeen.evictedReplay(packet.sender, packet.timestampMs, now)) {
            // Its sender was evicted, and this packet is no newer than the last one we had from it: maybe a replay.
            count { copy(evictedReplayDrops = evictedReplayDrops + 1) }
            return
        }
        val near = hasOwnPool(packet.sender)
        if (!broadcastSeen.canMakeRoom(packet.sender, near, now, ::isKnownPeer)) {
            // No room and nobody to evict, or this sender used its budget: refused. The eviction itself waits until
            // the packet verified ([admit]), so a forged packet evicts nobody.
            budgetDrop(near, now)
            return
        }
        val signature = packet.signature
        if (signature == null) {
            count { copy(badSignatureDrops = badSignatureDrops + 1) }
            return
        }
        if (packet.type == PacketType.GroupMessage && !GroupMessage.isShape(packet)) {
            return count { copy(malformedDrops = malformedDrops + 1) }
        }
        onNew(packet, bytes, ingress, now, near)
    }

    /** A broadcast that we don't have yet, and there is room for it. */
    private suspend fun onNew(packet: MeshPacket, bytes: ByteArray, ingress: LinkId, now: Long, near: Boolean) {
        val verifier = verifier
        val gate = gate
        if (verifier == null || gate == null) {
            count { copy(unknownSignerDrops = unknownSignerDrops + 1) }
            return
        }
        if (packet.type == PacketType.Announce) {
            onAnnounce(packet, bytes, ingress, now, near, verifier, gate)
        } else {
            val author = announced[packet.sender]
            if (author == null) hold(packet, bytes, ingress, now)
            else deliverMessage(packet, bytes, ingress, author, now, near, verifier)
        }
    }

    private suspend fun onAnnounce(
        packet: MeshPacket,
        bytes: ByteArray,
        ingress: LinkId,
        now: Long,
        near: Boolean,
        verifier: PacketVerifier,
        gate: AnnounceGate,
    ) {
        val announce =
            when (val decoded = Announce.decode(packet.payload)) {
                is Decoded.Ok -> decoded.value
                is Decoded.Malformed -> return count { copy(malformedDrops = malformedDrops + 1) }
            }
        if (
            verifier.peerIdOf(announce.noiseStaticKey, announce.signingKey) != packet.sender ||
                !verifier.isSignedBy(announce.signingKey, packet)
        ) {
            return count { copy(badSignatureDrops = badSignatureDrops + 1) }
        }
        val known = announced[packet.sender]
        if (known != null && !known.sameKeys(announce)) {
            // ADR-033 §3: a key change means a new peer; a known PeerId never takes other keys.
            return count { copy(badSignatureDrops = badSignatureDrops + 1) }
        }
        // With its keys gone from the cache, the same sequence is taken again: it brings the keys back.
        val lowest = known?.let { it.announceSeq + 1 } ?: sequences.highest(packet.sender, now) ?: 0
        if (announce.announceSeq < lowest) {
            // ADR-033 §2: the highest sequence per sender wins. Recorded, so the same packet is a duplicate, but only
            // if
            // there is room: an announce that changes nothing evicts nobody (re-review 5, U3). Refused, it costs one
            // more verify if it comes again.
            if (broadcastSeen.hasRoom(packet.sender, near, now)) {
                broadcastSeen.record(packet.sender, packet.packetId, near, now, packet.timestampMs)
            }
            return if (announce.announceSeq == known?.announceSeq) {
                count { copy(broadcastDedupDrops = broadcastDedupDrops + 1) }
            } else {
                count { copy(staleAnnounceDrops = staleAnnounceDrops + 1) }
            }
        }
        if (!gate.accept(packet.sender, announce.noiseStaticKey, announce.signingKey)) {
            return count { copy(badSignatureDrops = badSignatureDrops + 1) }
        }
        // Pinned here when the sender is in range now; the full re-evaluation runs on link changes only (review R7).
        announced.put(packet.sender, announce, inRange(packet.sender), now, ::inRange)
        sequences.put(packet.sender, announce.announceSeq, now, ::isKnownPeer)
        announceFrames.remove(packet.sender)
        announceFrames[packet.sender] = KeptAnnounce(packet, now)
        if (announceFrames.size > MAX_KEPT_ANNOUNCES) announceFrames.remove(announceFrames.keys.first())
        deliver(packet, bytes, ingress, now, near) {
            broadcastFlow.emit(
                ReceivedBroadcast.AnnounceReceived(
                    packet.sender,
                    packet.packetId,
                    packet.hops,
                    ingress,
                    packet.timestampMs,
                    announce,
                ),
            )
        }
        // ADR-033 §6: messages held for this sender are checked with the key just accepted.
        val waiting = held.remove(packet.sender) ?: return
        heldCount -= waiting.size
        for (h in waiting) {
            // The range now, once per held packet: the emit before it (the announce's, or the previous held
            // packet's) can suspend, and the sender's last link can go meanwhile (review 1.2, T3).
            val nearNow = hasOwnPool(packet.sender)
            if (broadcastSeen.contains(h.packet.sender, h.packet.packetId, now)) {
                count { copy(broadcastDedupDrops = broadcastDedupDrops + 1) }
            } else if (broadcastSeen.evictedReplay(h.packet.sender, h.packet.timestampMs, now)) {
                count { copy(evictedReplayDrops = evictedReplayDrops + 1) }
            } else if (!broadcastSeen.canMakeRoom(h.packet.sender, nearNow, now, ::isKnownPeer)) {
                budgetDrop(nearNow, now)
            } else {
                deliverMessage(h.packet, h.bytes, h.ingress, announce, now, nearNow, verifier)
            }
        }
    }

    /** A LIVE_MESSAGE, a GROUP_MESSAGE or a LIVE_VOICE of [author]. */
    private suspend fun deliverMessage(
        packet: MeshPacket,
        bytes: ByteArray,
        ingress: LinkId,
        author: Announce,
        now: Long,
        near: Boolean,
        verifier: PacketVerifier,
    ) {
        if (!verifier.isSignedBy(author.signingKey, packet)) {
            return count { copy(badSignatureDrops = badSignatureDrops + 1) }
        }
        if (packet.type == PacketType.GroupMessage) {
            return deliver(packet, bytes, ingress, now, near) {
                if (!groupFlow.tryEmit(ReceivedGroupPacket(packet, bytes, ingress)))
                    count { copy(groupPacketsDropped = groupPacketsDropped + 1) }
            }
        }
        if (packet.type == PacketType.LiveVoice) {
            val voice =
                when (val decoded = LiveVoice.decode(packet.payload)) {
                    is Decoded.Ok -> decoded.value
                    is Decoded.Malformed -> return count { copy(malformedDrops = malformedDrops + 1) }
                }
            return deliver(packet, bytes, ingress, now, near) {
                liveVoice?.onWord(packet, bytes, voice, ingress, author.signingKey)
            }
        }
        val message =
            when (val decoded = LiveMessage.decode(packet.payload)) {
                is Decoded.Ok -> decoded.value
                is Decoded.Malformed -> return count { copy(malformedDrops = malformedDrops + 1) }
            }
        deliver(packet, bytes, ingress, now, near) {
            broadcastFlow.emit(
                ReceivedBroadcast.LiveReceived(
                    packet.sender,
                    packet.packetId,
                    packet.hops,
                    ingress,
                    packet.timestampMs,
                    message,
                    author,
                ),
            )
        }
    }

    /**
     * Records a verified broadcast, evicting whole senders if a pool or the set is full ([BroadcastSeenSet.makeRoom]):
     * the newest first-seen first, never [isKnownPeer]. False (counted) when there is still no room.
     */
    private fun admit(packet: MeshPacket, near: Boolean, now: Long): Boolean {
        val evicted = broadcastSeen.makeRoom(packet.sender, near, now, ::isKnownPeer)
        if (evicted == BroadcastSeenSet.NO_ROOM) {
            budgetDrop(near, now)
            return false
        }
        if (evicted > 0) count { copy(broadcastSendersEvicted = broadcastSendersEvicted + evicted) }
        broadcastSeen.record(packet.sender, packet.packetId, near, now, packet.timestampMs)
        return true
    }

    /** Never evicted from the broadcast seen-set ([AnnounceGate.isKnownPeer]). */
    private fun isKnownPeer(peer: PeerId): Boolean = gate?.isKnownPeer(peer) == true

    private fun budgetDrop(inRange: Boolean, now: Long) {
        val full = broadcastSeen.isFull(now)
        count {
            if (full) copy(broadcastSetFullDrops = broadcastSetFullDrops + 1)
            else if (inRange) copy(broadcastBudgetDropsInRange = broadcastBudgetDropsInRange + 1)
            else copy(broadcastBudgetDrops = broadcastBudgetDrops + 1)
        }
    }

    /** [near]: the sender was in range when the packet was received, computed once per packet (review 1.2, S2). */
    private suspend fun deliver(
        packet: MeshPacket,
        bytes: ByteArray,
        ingress: LinkId,
        now: Long,
        near: Boolean,
        emit: suspend () -> Unit,
    ) {
        if (!admit(packet, near, now)) return
        count { copy(packetsIn = packetsIn + 1) }
        // The one place a broadcast goes on from: verified and recorded. Before the emit, which can suspend.
        broadcastRelay.onNew(packet, bytes, ingress)
        emit()
    }

    /**
     * ADR-033 §6: a LIVE_MESSAGE or GROUP_MESSAGE from a sender with no accepted announce waits
     * [AnnounceTiming.UNKNOWN_SIGNER_HOLD_MS] (at most [AnnounceTiming.MAX_HELD] in all,
     * [AnnounceTiming.MAX_HELD_PER_SENDER] per sender) and we ask the link it came on for the announce (once per sender
     * and link). It changes no state until verified: not recorded, not counted as received.
     */
    private fun hold(packet: MeshPacket, bytes: ByteArray, ingress: LinkId, now: Long) {
        val waiting = held[packet.sender]
        // The same packet: every signed byte and the signature equal (hops may differ). A forged copy (same id, other
        // bytes or another signature) held first must not make the genuine one a duplicate (review 1.2 R1): the
        // signature is checked only once the announce comes.
        if (waiting != null && waiting.any { it.samePacket(packet) }) {
            return count { copy(broadcastDedupDrops = broadcastDedupDrops + 1) }
        }
        // One request per (sender, link) per hold time: the first copy may have come from a forger that never answers
        // (R1). Sent before the cap check (S3): with the hold full of forged copies, the sender's own link is still
        // asked, so the loss lasts one request's round trip, not until the sender's next scheduled announce.
        askOnce(packet.sender, ingress, now)
        if (heldCount >= AnnounceTiming.MAX_HELD || (waiting?.size ?: 0) >= AnnounceTiming.MAX_HELD_PER_SENDER) {
            // Over the cap the message is lost (Live has no retry, a group has its repeats); only the held ones wait
            // for the announce.
            return count { copy(unknownSignerDrops = unknownSignerDrops + 1) }
        }
        val entry = Held(packet, bytes, ingress)
        held.getOrPut(packet.sender) { mutableListOf() } += entry
        heldCount++
        scope.launch {
            delay(AnnounceTiming.UNKNOWN_SIGNER_HOLD_MS)
            val list = held[packet.sender] ?: return@launch
            if (!list.remove(entry)) return@launch
            heldCount--
            if (list.isEmpty()) held.remove(packet.sender)
            count { copy(unknownSignerDrops = unknownSignerDrops + 1) }
        }
    }

    private fun askOnce(sender: PeerId, link: LinkId, now: Long) {
        val iterator = asked.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (now - entry.value < AnnounceTiming.UNKNOWN_SIGNER_HOLD_MS && asked.size < MAX_ASKED) break
            iterator.remove()
        }
        val key = sender to link
        if (asked.containsKey(key)) return
        asked[key] = now
        if (links.sendAnnounceRequest(link, sender) == SendResult.Queued) {
            count { copy(announceRequestsSent = announceRequestsSent + 1) }
        }
    }

    private class Held(val packet: MeshPacket, val bytes: ByteArray, val ingress: LinkId) {
        private val signed = PacketCodec.signedBytes(packet)

        fun samePacket(other: MeshPacket): Boolean =
            packet.packetId == other.packetId &&
                packet.signature.contentEquals(other.signature) &&
                signed.contentEquals(PacketCodec.signedBytes(other))
    }

    /**
     * ADR-033 §7: the neighbor on [request]'s link asks for an announce. We answer on that link only, at most once per
     * [AnnounceTiming.ANSWER_SPACING_MS] per link: for our own `PeerId` with the current announce, for another phone
     * with the last one we accepted, as its sender signed it.
     */
    private fun onAnnounceRequest(request: AnnounceRequest) {
        val now = clock.nowMs()
        val last = lastAnswer[request.link]
        if (last != null && now - last < AnnounceTiming.ANSWER_SPACING_MS) return
        val sent =
            if (request.peerId == self) {
                if (currentAnnounce.value == null || signer == null) return
                announceOn(request.link) is BroadcastResult.Sent
            } else {
                val frame = keptAnnounce(request.peerId, now) ?: return
                links.send(request.link, Channel.Mesh, frame, TrafficClass.Relay) == SendResult.Queued
            }
        lastAnswer[request.link] = now
        if (sent) count { copy(announceRequestsAnswered = announceRequestsAnswered + 1) }
    }

    private class KeptAnnounce(val packet: MeshPacket, val at: Long)

    /**
     * The kept announce of [peer] as a relay sends it, or null when we have not heard it lately: an old one would show
     * a phone that is gone, and tell anyone who asks that it was here. One hop only while [peer] is our neighbor, since
     * that is what one hop means to the next phone.
     */
    private fun keptAnnounce(peer: PeerId, now: Long): ByteArray? {
        val kept = announceFrames[peer]?.takeIf { now - it.at < MeshPeerDirectory.SILENT_MS } ?: return null
        val here = links.links.value.values.any { it.neighborHint == peer }
        val hops = kept.packet.hops.coerceAtLeast(if (here) 0 else 1) + 1
        if (hops > kept.packet.initialTtl || abs(kept.packet.timestampMs - wall.nowEpochMs()) > MAX_SKEW_MS) return null
        return PacketCodec.encode(kept.packet.withHops(hops))
    }

    /**
     * ADR-028: a packet for us is hop-acked only once the session layer opened it, with the epoch of the session that
     * opened it; every fragment that carried it is acked. Hops onto the router's own context.
     */
    override fun ackOpened(packet: ReceivedPacket, epoch: Int) {
        scope.launch {
            for (part in packet.parts) {
                openedEpochs[part.value] = epoch
                if (openedEpochs.size > OPENED_MEMORY) openedEpochs.remove(openedEpochs.keys.first())
                owe(packet.ingress, part, epoch)
            }
        }
    }

    /** Runs on the router's single coroutine context, like [onFrame], so [owedAcks] is confined to it. */
    private fun owe(link: LinkId, packetId: PacketId, epoch: Int) {
        val key = link to epoch
        val owed = owedAcks.getOrPut(key) { mutableListOf() }
        owed += packetId.value
        when {
            owed.size >= HOP_ACK_BATCH -> flush(key)
            owed.size == 1 ->
                scope.launch {
                    delay(HOP_ACK_DELAY_MS)
                    flush(key)
                }
        }
    }

    private fun flush(key: Pair<LinkId, Int>) {
        val owed = owedAcks.remove(key) ?: return
        if (owed.isEmpty()) return
        links.sendHopAck(key.first, owed, key.second)
        count { copy(hopAcksSent = hopAcksSent + owed.size) }
    }

    private inline fun count(change: MeshCounters.() -> MeshCounters) = mutableCounters.update(change)

    private companion object {
        /** Recent (sender, link) announce requests remembered; past it the oldest goes and may be asked again. */
        const val MAX_ASKED = 256

        const val MAX_KEPT_ANNOUNCES = 256

        /** Architecture §5.7: packets more than 15 min from local time are dropped. */
        const val MAX_SKEW_MS = 15 * 60_000L

        /** ADR-028: one LINK_ACK carries up to 32 ids; owed acks wait at most 50 ms. */
        const val HOP_ACK_BATCH = 32
        const val HOP_ACK_DELAY_MS = 50L

        /** ANNOUNCE, LEAVE, LIVE_MESSAGE, LIVE_VOICE, GROUP_MESSAGE: §5.5 routes them as broadcasts only. */
        val BROADCAST_ONLY_TYPES = setOf(0x01, 0x02, 0x03, 0x06, 0x20)

        /** The broadcasts whose signature we can check, and so take and relay. */
        val SIGNED_TYPES =
            setOf(PacketType.Announce, PacketType.LiveMessage, PacketType.LiveVoice, PacketType.GroupMessage)

        /** Opened packet ids remembered for re-acking duplicates (well over a window of in-flight packets). */
        const val OPENED_MEMORY = 4_096
    }
}
