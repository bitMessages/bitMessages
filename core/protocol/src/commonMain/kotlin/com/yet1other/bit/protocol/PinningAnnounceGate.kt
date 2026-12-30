package com.yet1other.bit.protocol

import com.yet1other.bit.mesh.AnnounceGate
import com.yet1other.bit.transport.PeerId
import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The protocol side's decision on announces (ADR-033 §3): an announce must carry the keys the handshake proved
 * (ADR-029) while a session with its sender exists, and the keys pinned for it before. Every state is an immutable
 * snapshot, so any thread may call it.
 *
 * Pins live in memory, at most [maxPins], oldest first out, never one with a session. Losing one is safe: the `PeerId`
 * itself is a hash of the keys, and the mesh checks that first.
 *
 * [known] is the user's own relationship with a peer ([AnnounceGate.isKnownPeer]), from the side that has the database.
 * A pin or a session made here never makes a peer known.
 */
class PinningAnnounceGate(
    private val maxPins: Int = MAX_PINS,
    private val known: (PeerId) -> Boolean,
) : AnnounceGate {
    private class Pin(val noiseKey: ByteArray, val signingKey: ByteArray)

    private val pins = MutableStateFlow<Map<PeerId, Pin>>(emptyMap())

    @Volatile private var sessions: SessionLayer? = null

    /** The session layer is built on top of the router, so after this gate. Until then nobody has a session. */
    fun attach(sessions: SessionLayer) {
        this.sessions = sessions
    }

    override fun accept(sender: PeerId, noiseStaticKey: ByteArray, signingKey: ByteArray): Boolean {
        val proven = sessions?.establishedPeer(sender)
        if (
            proven != null &&
                !(proven.noiseKey.contentEquals(noiseStaticKey) && proven.signingKey.contentEquals(signingKey))
        ) {
            return false
        }
        while (true) {
            val now = pins.value
            val pin = now[sender]
            if (pin != null)
                return pin.noiseKey.contentEquals(noiseStaticKey) && pin.signingKey.contentEquals(signingKey)
            val next = LinkedHashMap(now) // insertion order = age
            if (next.size >= maxPins) next.keys.firstOrNull { !hasSession(it) }?.let(next::remove)
            next[sender] = Pin(noiseStaticKey, signingKey)
            if (pins.compareAndSet(now, next)) return true
        }
    }

    override fun hasSession(peer: PeerId): Boolean = sessions?.establishedPeer(peer) != null

    override fun isKnownPeer(peer: PeerId): Boolean = known(peer)

    private companion object {
        /** As many as the mesh keeps announces for (1 024 pinned and 256 others, ADR-033 §4). */
        const val MAX_PINS = 1_280
    }
}
