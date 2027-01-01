package com.yet1other.bit.mesh.live

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.mesh.MeshCounters
import com.yet1other.bit.mesh.PacketMaker
import com.yet1other.bit.mesh.PacketVerifier
import com.yet1other.bit.mesh.isSignedBy
import com.yet1other.bit.mesh.wire.LiveVoice
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkInfo
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SpeechWant
import com.yet1other.bit.transport.TrafficClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The Live call in this phone: who has the floor, the sound for the user, and the sound for neighbors that asked.
 *
 * The start and the end of a talk reach it as every broadcast does, verified and passed on by the router ([onWord]).
 * The sound goes a way of its own, and only over links that want it: at most [CallLimits.LIVE_HOPS] in a row, and to
 * [CallLimits.LIVE_LINKS] neighbors. It is taken only for the talk on the floor and from a neighbor that we asked, and
 * its signature is checked before it is heard or passed on.
 *
 * Runs on the router's serial coroutine context; what [LivePackets] offers hops onto it.
 */
internal class LiveVoiceRelay(
    private val self: PeerId,
    private val links: LinkManager,
    private val scope: CoroutineScope,
    private val clock: MonotonicClock,
    private val packets: PacketMaker,
    private val verifier: PacketVerifier,
    private val count: (MeshCounters.() -> MeshCounters) -> Unit,
) : LivePackets {
    private val order = TalkOrder(verifier::digest)
    private val shares = TalkShares()
    private val distrust = Distrust()
    private val out = SoundOut(links, clock)

    /** Talks that go on, and when the others were over: an id counts once. */
    private val talks = LinkedHashMap<Long, KnownTalk>()
    private val over = LinkedHashMap<Pair<PeerId, Long>, Long>()
    private var current: KnownTalk? = null
    private var source: SoundSource? = null
    private var isListening = false
    private var expiry: Job? = null
    private var known = emptySet<LinkId>()

    private val mutableFloor = MutableStateFlow(LiveFloor())
    private val soundFlow =
        MutableSharedFlow<LiveSound>(extraBufferCapacity = WAITING, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val floor: StateFlow<LiveFloor> = mutableFloor.asStateFlow()
    override val sounds: Flow<LiveSound> = soundFlow.asSharedFlow()

    init {
        scope.launch { links.speechWants.collect(::onWant) }
    }

    override fun listen(on: Boolean) = onRouter {
        isListening = on
        follow()
    }

    override fun start() = onRouter {
        val now = clock.nowMs()
        settle(now)
        if (current != null || now < shares.freeAt(self)) return@onRouter
        val voice = LiveVoice.Start(packets.newId(), LiveVoice.OPUS)
        val packet = sign(voice)
        val turnMs = minOf(CallLimits.LIVE_TURN_MS, shares.left(self, now))
        val talk = KnownTalk(voice.talkId, packet, PacketCodec.encode(packet), signingKey = null, now, now + turnMs)
        talks[talk.id] = talk
        broadcast(talk.frame, links.links.value.keys)
        settle(now)
    }

    override fun say(id: Long, sound: ByteArray) = onRouter {
        val talk = current?.takeIf { it.isMine && it.id == id && it.next < LiveVoice.PACKETS } ?: return@onRouter
        val voice = LiveVoice.Sound(id, talk.next++, sound)
        // Nobody asked: the signature would be for nothing.
        if (talk.wants.isNotEmpty()) out.send(talk, PacketCodec.encode(sign(voice)))
    }

    override fun end(id: Long) = onRouter {
        val talk = talks[id]?.takeIf { it.isMine } ?: return@onRouter
        end(talk, clock.nowMs())
        settle(clock.nowMs())
    }

    /** A Start or an End of another phone, verified with [signingKey], for the first time. [bytes]: the packet. */
    fun onWord(packet: MeshPacket, bytes: ByteArray, voice: LiveVoice, ingress: LinkId, signingKey: ByteArray) {
        val now = clock.nowMs()
        when (voice) {
            is LiveVoice.Start -> {
                if (!mayStart(packet.sender, voice.talkId, now)) return
                val until = now + CallLimits.LIVE_TURN_MS + CallLimits.LIVE_SLACK_MS
                val knowsCodec = voice.codec == LiveVoice.OPUS
                val talk = KnownTalk(voice.talkId, packet, bytes, signingKey, now, until, knowsCodec)
                talk.sources[neighbor(ingress) ?: packet.sender] = packet.hops
                // Its end was lost.
                talks.values.firstOrNull { it.speaker == packet.sender }?.let { finish(it, now) }
                if (talks.size >= MAX_TALKS) finish(talks.values.maxBy { it.start.timestampMs }, now)
                talks[talk.id] = talk
            }
            is LiveVoice.End -> {
                val talk = talks[voice.talkId]
                // It can overtake its start, which then counts no more.
                if (talk == null) remember(packet.sender, voice.talkId, now)
                else if (talk.speaker == packet.sender) finish(talk, now)
            }
            is LiveVoice.Sound -> return
        }
        settle(now)
    }

    /** The start of a talk once more, from another neighbor: that one has the sound too. */
    fun onStartCopy(packet: MeshPacket, ingress: LinkId) {
        val from = neighbor(ingress) ?: return
        val talk = talks.values.firstOrNull { it.start.packetId == packet.packetId && it.speaker == packet.sender }
        if (talk == null || talk.isMine) return
        talk.sources.getOrPut(from) { packet.hops }
        follow()
        show()
    }

    fun onSound(packet: MeshPacket, bytes: ByteArray, ingress: LinkId) {
        val sound = (LiveVoice.decode(packet.payload) as? Decoded.Ok)?.value as? LiveVoice.Sound
        val isTaken = sound != null && takes(packet, bytes, sound, ingress)
        count { if (isTaken) copy(liveSounds = liveSounds + 1) else copy(liveSoundDrops = liveSoundDrops + 1) }
    }

    private fun takes(packet: MeshPacket, bytes: ByteArray, voice: LiveVoice.Sound, ingress: LinkId): Boolean {
        val talk = current ?: return false
        val key = talk.signingKey ?: return false
        val wanted = talk.id == voice.talkId && talk.speaker == packet.sender && source?.isAsked(ingress) == true
        if (!wanted || !talk.window.isNew(voice.number.toLong())) return false
        val from = neighbor(ingress) ?: return false
        val now = clock.nowMs()
        if (!verifier.isSignedBy(key, packet)) {
            if (distrust.onWrong(from, now)) source?.drop(ingress)
            return false
        }
        distrust.onRight(from)
        talk.window.add(voice.number.toLong())
        source?.onSound(ingress)
        if (!talk.share.take(now)) return false
        if (isListening) soundFlow.tryEmit(LiveSound(talk.id, voice.number, voice.sound))
        if (packet.hops + 1 < CallLimits.LIVE_HOPS && talk.wants.isNotEmpty()) {
            out.send(talk, PacketCodec.relayed(bytes, packet.initialTtl, packet.hops))
            follow()
        }
        return true
    }

    fun onLinks(ready: Map<LinkId, LinkInfo>) {
        out.onLinks(ready)
        talks.values.forEach { it.wants.retainAll(ready.keys) }
        source?.onLinks(ready)
        val new = ready.keys - known
        known = ready.keys
        // Who comes near while somebody speaks hears of it from us.
        current?.let { talk ->
            broadcast(frameFor(talk) ?: return@let, new.filter { isNews(talk, ready.getValue(it)) })
        }
        follow()
    }

    private fun isNews(talk: KnownTalk, link: LinkInfo) =
        link.neighborHint != talk.speaker && link.neighborHint !in talk.sources

    private fun frameFor(talk: KnownTalk): ByteArray? {
        val packet = talk.start
        if (talk.isMine) return talk.frame
        return if (packet.hops < packet.initialTtl) PacketCodec.relayed(talk.frame, packet.initialTtl, packet.hops)
        else null
    }

    private fun onWant(want: SpeechWant) {
        val talk = talks[want.talkId] ?: return
        if (!want.on) talk.wants -= want.link
        else if (out.want(talk, want.link)) {
            // It has no sound itself, or it would not ask.
            source?.takeIf { it.talk === talk }?.drop(want.link)
        }
        follow()
    }

    private fun mayStart(speaker: PeerId, id: Long, now: Long): Boolean {
        over.entries.removeAll { now - it.value > CallLimits.LIVE_ID_KEPT_MS }
        val isNew = id !in talks && speaker to id !in over
        val isRested = now + CallLimits.LIVE_SLACK_MS >= shares.freeAt(speaker)
        return isNew && isRested && speaker != self
    }

    /** Decides who has the floor, stops what has lost it, and starts what follows from that. */
    private fun settle(now: Long) {
        talks.values.filter { it.untilMs <= now }.forEach { if (it.isMine) end(it, now) else finish(it, now) }
        val first = order.first(talks.values)
        for (talk in talks.values.filter { it !== first && !it.isBeaten }) {
            talk.isBeaten = true
            talk.untilMs = minOf(talk.untilMs, now + CallLimits.LIVE_PAUSE_MS)
            if (talk.isMine) end(talk, now)
        }
        current = first
        follow()
        show()
        expiry?.cancel()
        val next = talks.values.minOfOrNull { it.untilMs } ?: return
        expiry = scope.launch {
            delay(next - clock.nowMs())
            // No more cancelled by the settling that it starts.
            expiry = null
            settle(clock.nowMs())
        }
    }

    /** Our own talk. */
    private fun end(talk: KnownTalk, now: Long) {
        broadcast(PacketCodec.encode(sign(LiveVoice.End(talk.id))), links.links.value.keys)
        finish(talk, now)
    }

    private fun finish(talk: KnownTalk, now: Long) {
        // It can be over already, with the one that beat it.
        if (talks.remove(talk.id) == null) return
        remember(talk.speaker, talk.id, now)
        shares.add(talk.speaker, talk.sinceMs, now)
        // Those that it beat have stopped: none of them gets the floor back.
        if (talk === current) talks.values.filter { it.isBeaten }.forEach { finish(it, now) }
    }

    private fun remember(speaker: PeerId, id: Long, now: Long) {
        if (over.size >= MAX_OVER) over.remove(over.keys.first())
        over[speaker to id] = now
    }

    /** Asks for the sound of the current talk as long as somebody here or next to us wants it. */
    private fun follow() {
        val talk = current?.takeIf { !it.isMine && it.inReach && (isListening || it.wants.isNotEmpty()) }
        if (source?.talk === talk) return
        source?.stop()
        source = talk?.let {
            SoundSource(it, links, scope, clock, { peer -> distrust.isIgnored(peer, clock.nowMs()) }) { onSilent(it) }
        }
        source?.start()
    }

    private fun onSilent(talk: KnownTalk) {
        talk.wants.clear()
        if (isListening) finish(talk, clock.nowMs())
        settle(clock.nowMs())
    }

    private fun show() {
        mutableFloor.value = LiveFloor(current?.shown(), shares.freeAt(self))
    }

    private fun sign(voice: LiveVoice): MeshPacket = packets.signed(voice.type) { voice.encode() }

    private fun neighbor(link: LinkId): PeerId? = links.links.value[link]?.neighborHint

    private fun broadcast(frame: ByteArray, targets: Collection<LinkId>) = targets.forEach {
        links.send(it, Channel.Mesh, frame, TrafficClass.Broadcast)
    }

    private fun onRouter(action: () -> Unit) {
        scope.launch { action() }
    }

    private companion object {
        /** Three seconds of sound for a collector that is late. */
        const val WAITING = 50

        /** At once, in all of the mesh. */
        const val MAX_TALKS = 16
        const val MAX_OVER = 1_024
    }
}
