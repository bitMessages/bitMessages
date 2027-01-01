package com.yet1other.bit.mesh

import com.yet1other.bit.transport.AnnounceRequest
import com.yet1other.bit.transport.Bearer
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.HopAck
import com.yet1other.bit.transport.InboundFrame
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkInfo
import com.yet1other.bit.transport.LinkManager
import com.yet1other.bit.transport.LinkRole
import com.yet1other.bit.transport.LinkUpEvent
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.SpeechSendResult
import com.yet1other.bit.transport.SpeechWant
import com.yet1other.bit.transport.TrafficClass
import com.yet1other.bit.transport.link.LinkEvent
import com.yet1other.bit.transport.link.LinkManagerState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update

/** A link manager with Ready links set by the test: records what is sent, delivers what the test injects. */
class FakeLinks(self: PeerId) : LinkManager {
    class Sent(val link: LinkId, val channel: Channel, val bytes: ByteArray, val cls: TrafficClass)

    override val state = MutableStateFlow(LinkManagerState(self))

    override fun offer(event: LinkEvent) = true

    override val links = MutableStateFlow<Map<LinkId, LinkInfo>>(emptyMap())
    private val inboundFlow = MutableSharedFlow<InboundFrame>()
    override val inbound: Flow<InboundFrame> = inboundFlow
    private val hopAckFlow = MutableSharedFlow<HopAck>()
    override val hopAcks: Flow<HopAck> = hopAckFlow

    /** The neighbor on [link] hop-acks [packetIds]. */
    suspend fun hopAck(link: LinkId, vararg packetIds: Long, epoch: Int = 0) =
        hopAckFlow.emit(HopAck(link, packetIds.toList(), epoch))

    /** Hop acks the router sent: (link, packet id, epoch). */
    val hopAcksSent = mutableListOf<Triple<LinkId, Long, Int>>()
    override val linkUps: Flow<LinkUpEvent> = emptyFlow()

    val sent = mutableListOf<Sent>()

    /** ANNOUNCE_REQUESTs the router sent: (link, peer). */
    val announceRequestsSent = mutableListOf<Pair<LinkId, PeerId>>()
    private val announceRequestFlow = MutableSharedFlow<AnnounceRequest>()
    override val announceRequests: Flow<AnnounceRequest> = announceRequestFlow

    /** The neighbor on [link] asks for the announce of [peer]. */
    suspend fun requestAnnounce(link: LinkId, peer: PeerId) = announceRequestFlow.emit(AnnounceRequest(link, peer))

    override fun sendAnnounceRequest(link: LinkId, peerId: PeerId): SendResult {
        if (link !in links.value) return SendResult.LinkGone
        announceRequestsSent += link to peerId
        return SendResult.Queued
    }

    /** Packet ids whose hop ack the router asked the link to watch for, in order. */
    val awaitedAcks = mutableListOf<Long>()

    override fun sendAwaitingHopAck(
        link: LinkId,
        frame: ByteArray,
        packetId: Long,
        onWritten: (() -> Unit)?,
    ): SendResult =
        send(link, Channel.Mesh, frame, TrafficClass.Directed, onWritten).also {
            if (it == SendResult.Queued) awaitedAcks += packetId
        }

    /** Links whose queue answers QueueFull. */
    var full: Set<LinkId> = emptySet()

    /** Links that queue frames but write none until [write]. */
    var stuck: Set<LinkId> = emptySet()
    private val unwritten = mutableListOf<() -> Unit>()

    /** The stuck writes end now. */
    fun write() {
        stuck = emptySet()
        unwritten.toList().also { unwritten.clear() }.forEach { it() }
    }

    /** Called for every frame queued: lets two fakes form a pair of phones. */
    var onSent: (Sent) -> Unit = {}

    fun gone(link: LinkId) = links.update { it - link }

    fun ready(id: Long, neighbor: PeerId): LinkId {
        val link = LinkId(id)
        links.update { it + (link to LinkInfo(link, LinkRole.Central, Bearer.Gatt, neighbor, maxSegment = 180)) }
        return link
    }

    /** Suspends until the router took the frame (the router collects on an unconfined test dispatcher). */
    suspend fun deliver(link: LinkId, bytes: ByteArray) = inboundFlow.emit(InboundFrame(link, Channel.Mesh, bytes))

    override fun send(
        link: LinkId,
        channel: Channel,
        frame: ByteArray,
        cls: TrafficClass,
        onWritten: (() -> Unit)?,
    ): SendResult {
        if (link !in links.value) return SendResult.LinkGone
        if (link in full) return SendResult.QueueFull
        val record = Sent(link, channel, frame, cls)
        sent += record
        if (link !in stuck) onWritten?.invoke() else if (onWritten != null) unwritten += onWritten
        onSent(record)
        return SendResult.Queued
    }

    class Speech(val link: LinkId, val talk: Long, val bytes: ByteArray)

    val speech = mutableListOf<Speech>()

    /** Called for every frame of sound: lets fakes form phones. */
    var onSpeech: (Speech) -> Unit = {}

    /** Links whose queue of sound is full: each frame drops the oldest. */
    var speechFull: Set<LinkId> = emptySet()

    override fun sendSpeech(link: LinkId, talk: Long, frame: ByteArray): SpeechSendResult {
        if (link !in links.value) return SpeechSendResult.LinkGone
        val record = Speech(link, talk, frame)
        speech += record
        onSpeech(record)
        return if (link in speechFull) SpeechSendResult.DroppedOldest else SpeechSendResult.Queued
    }

    /** SPEECH_WANTs the router sent. */
    val wantsSent = mutableListOf<SpeechWant>()
    private val speechWantFlow = MutableSharedFlow<SpeechWant>()
    override val speechWants: Flow<SpeechWant> = speechWantFlow

    /** The neighbor on [link] asks for the sound of [talk], or no more. */
    suspend fun want(link: LinkId, talk: Long, on: Boolean = true) = speechWantFlow.emit(SpeechWant(link, talk, on))

    override fun sendSpeechWant(link: LinkId, talkId: Long, on: Boolean): SendResult {
        if (link !in links.value) return SendResult.LinkGone
        wantsSent += SpeechWant(link, talkId, on)
        return SendResult.Queued
    }

    override fun sendHopAck(link: LinkId, packetIds: List<Long>, epoch: Int) {
        packetIds.forEach { hopAcksSent += Triple(link, it, epoch) }
    }

    override fun start() = Unit

    override fun stop() = Unit

    override fun disconnectAll() = Unit
}
