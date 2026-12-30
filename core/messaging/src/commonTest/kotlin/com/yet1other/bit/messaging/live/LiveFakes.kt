package com.yet1other.bit.messaging.live

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.crypto.X25519
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.PacketCodec
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.mesh.wire.SignedBroadcast
import com.yet1other.bit.protocol.IdentityPacketSigner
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
import com.yet1other.bit.transport.TrafficClass
import com.yet1other.bit.transport.link.Link
import com.yet1other.bit.transport.link.LinkEvent
import com.yet1other.bit.transport.link.LinkManagerState
import com.yet1other.bit.transport.link.LinkPhase
import com.yet1other.bit.transport.link.LinkReducer
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.vault.IdentityKeys
import kotlin.random.Random
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update

/** Ready links set by the test; records what is sent and delivers what the test injects. */
internal class FakeLinks(self: PeerId) : LinkManager {
    override val state = MutableStateFlow(LinkManagerState(self, adapterOn = true, adapterChanges = 1))

    override fun offer(event: LinkEvent) = true

    override val links = MutableStateFlow<Map<LinkId, LinkInfo>>(emptyMap())
    private val frames = MutableSharedFlow<InboundFrame>()
    override val inbound: Flow<InboundFrame> = frames
    override val hopAcks: Flow<HopAck> = emptyFlow()
    override val linkUps: Flow<LinkUpEvent> = emptyFlow()

    /** Every broadcast queued: its link and the packet. */
    val sent = mutableListOf<Pair<LinkId, MeshPacket>>()

    fun ready(id: Long, neighbor: PeerId): LinkId =
        LinkId(id).also { link ->
            val nonce = List(16) { 1.toByte() }
            val new =
                Link(
                    link,
                    RadioDeviceRef.Remote("$id"),
                    LinkRole.Central,
                    LinkPhase.Ready,
                    180,
                    neighbor,
                    peerNonce = nonce,
                    ownNonce = nonce,
                )
            state.update { it.copy(links = it.links + (link to new)) }
            links.update { it + (link to LinkInfo(link, LinkRole.Central, Bearer.Gatt, neighbor, maxSegment = 180)) }
        }

    fun gone(link: LinkId) {
        state.update { it.copy(links = it.links - link) }
        links.update { it - link }
    }

    /** As the link manager: with Bluetooth off every link is gone. */
    fun bluetooth(on: Boolean) {
        state.update { LinkReducer().reduce(it, LinkEvent.AdapterChanged(on)).state }
        links.update { if (on) it else emptyMap() }
    }

    suspend fun deliver(link: LinkId, frame: ByteArray) = frames.emit(InboundFrame(link, Channel.Mesh, frame))

    /** The announces sent so far: link and sequence. */
    fun announces(): List<Pair<LinkId, Announce>> = sent.mapNotNull { (link, packet) ->
        (Announce.decode(packet.payload) as? Decoded.Ok)?.let { link to it.value }
    }

    override fun send(
        link: LinkId,
        channel: Channel,
        frame: ByteArray,
        cls: TrafficClass,
        onWritten: (() -> Unit)?,
    ): SendResult {
        if (link !in links.value) return SendResult.LinkGone
        sent += link to (PacketCodec.decode(frame) as Decoded.Ok).value
        return SendResult.Queued
    }

    override fun sendAwaitingHopAck(
        link: LinkId,
        frame: ByteArray,
        packetId: Long,
        onWritten: (() -> Unit)?,
    ): SendResult = send(link, Channel.Mesh, frame, TrafficClass.Directed, onWritten)

    override fun sendHopAck(link: LinkId, packetIds: List<Long>, epoch: Int) = Unit

    override fun start() = Unit

    override fun stop() = Unit

    override fun disconnectAll() = Unit
}

internal fun seededKeys(seed: Int): IdentityKeys {
    val random = Random(seed)
    return IdentityKeys(X25519.keyPair(random.nextBytes(32)), Ed25519.keyPair(random.nextBytes(32)))
}

/** Another phone, as the frames it puts on the air. */
internal class Remote(seed: Int, private val nowMs: () -> Long) {
    val keys = seededKeys(seed)
    private val signer = IdentityPacketSigner(keys)
    private val ids = RandomBytes { Random(seed * 1_000 + ++count).nextBytes(it) }
    private var count = 0
    private var seq = 0L
    val peer: PeerId
        get() = signer.self

    fun announce(nickname: String = "Alex"): ByteArray =
        frame(Announce(nickname, keys.noiseStatic.publicKey, keys.signing.publicKey, ++seq))

    fun frame(payload: SignedBroadcast): ByteArray {
        val packet =
            MeshPacket(
                type = payload.type,
                initialTtl = 7,
                hops = 0,
                padded = false,
                fragmentOfSigned = false,
                timestampMs = nowMs(),
                packetId = PacketId(ids.next(8).fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xFF) }),
                sender = peer,
                recipient = null,
                payload = payload.encode(),
                signature = null,
            )
        return PacketCodec.encode(packet.withSignature(signer.sign(PacketCodec.signedBytes(packet))))
    }
}
