package com.yet1other.bit.protocol

import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What protects and carries inner payloads end to end (architecture §2.4): one Noise session per peer
 * ([SessionManager]). `:core:messaging` sends and receives inner payloads through it and never sees a key.
 */
interface SessionLayer {
    /** Seals [inner] for [to] and hands it to the mesh. Suspends only for the session owner's turn. */
    suspend fun send(to: PeerId, inner: ByteArray): SessionSendResult

    /**
     * [send] only over the link that [to] proved to be at the other end of ([bound]): never over a relay or another
     * link. NoRoute when there is none. The default, for test doubles of other modules, has none.
     */
    suspend fun sendBound(to: PeerId, inner: ByteArray): SessionSendResult = SessionSendResult.NoRoute

    /**
     * The Ready link of each peer that proved in its session, with LINK_BIND, to be at the other end of it (ADR-013).
     * It is gone with the link and with the session, and stays over a renewal of the session with the same keys.
     */
    val bound: StateFlow<Map<PeerId, LinkId>>
        get() = NO_LINKS

    /** Opened inner payloads, after the replay window. */
    val received: Flow<InboundPayload>

    /**
     * [peer] did not answer end to end what was sent in its session: it may have restarted behind relays, and then it
     * cannot open anything and cannot say so (ADR-030 amendment 2). Starts a handshake beside the session, unless the
     * peer has a link of its own or something of it opened lately. Never suspends; the session stays in use meanwhile.
     */
    fun doubt(peer: PeerId) = Unit

    /**
     * Ends every session and handshake of a run that is over and zeroes their keys. What an earlier handshake or a
     * crypto provider copied is left to the garbage collector, and the identity keys stay with their owner. Call it
     * only once the scope of this layer is cancelled and joined: the keys have one owner. A [send] that still waits, or
     * comes later, gets an answer and sends nothing. No default: an implementation with keys must not forget it.
     */
    fun close()

    /** Peers with an Established session: M2 reachability ("Nearby") and the lock icon. */
    val established: StateFlow<Set<PeerId>>

    /**
     * The keys the handshake of the current session with [peer] proved (ADR-029), or null without a session. Any
     * thread; never suspends.
     */
    fun establishedPeer(peer: PeerId): EstablishedPeer?

    /** Each time a session is Established: the peer's proven keys (ADR-029), for its `peer` row. */
    val peers: Flow<EstablishedPeer>

    val counters: StateFlow<SessionCounters>

    /**
     * What this phone's handshake says it understands: whoever takes a payload that needs a feature asks this, so that
     * saying it and doing it are one switch.
     */
    val announced: PeerCapabilities

    /**
     * What each peer's app understands, from its latest handshake. Updated before [peers] and [established] show the
     * session, so a send that follows either sees it. A peer never seen reads as [PeerCapabilities.NONE].
     */
    val capabilities: StateFlow<Map<PeerId, PeerCapabilities>>
        get() = NO_CAPABILITIES
}

private val NO_LINKS: StateFlow<Map<PeerId, LinkId>> = MutableStateFlow(emptyMap())
private val NO_CAPABILITIES: StateFlow<Map<PeerId, PeerCapabilities>> = MutableStateFlow(emptyMap())
