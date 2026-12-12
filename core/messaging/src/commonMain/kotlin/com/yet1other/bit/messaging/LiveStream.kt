package com.yet1other.bit.messaging

import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.flow.SharedFlow

/**
 * The public Live area over direct links (M3 phase 1, ADR-011): what the phones in the area send, and a broadcast to
 * them. Signed, not encrypted; never in the Outbox, no delivery status. It lives as long as the process: one stream
 * over every run of the [MeshRuntime]. `:core:data` adapts it to its `LiveSource`.
 */
interface LiveStream {
    /**
     * One stream in arrival order. It carries only packets that passed every check of the mesh: the signature by the
     * announced key, the 15 min window, the dedup; never our own.
     *
     * An emission suspends until every collector took the event and nothing is dropped or conflated, so a collector
     * that stays busy stops the mesh from reading (private packets too): store and return. Not replayed: collect it
     * before [MeshRuntime.start], undispatched, with nothing in between that launches (`buffer`, `flowOn`, `shareIn`);
     * events without a collector are lost.
     */
    val events: SharedFlow<LiveStreamEvent>

    /**
     * Signs a message and queues it on every Ready link. False when no link took it or the runtime does not run: it is
     * not sent later. The mesh stamps the signed send time. [messageId] and [replyTo] are 16 B, [text] is 1..500 B of
     * UTF-8 (`LiveText.normalize`); anything else throws [IllegalArgumentException].
     */
    suspend fun broadcast(messageId: ByteArray, text: String, replyTo: ByteArray? = null): Boolean
}

sealed interface LiveStreamEvent {
    /** Peers in the area now: those with a Ready link to us whose announce came since that link is up. */
    data class AreaChanged(val inArea: Int) : LiveStreamEvent

    /** The first announce of [sender] since it was out of the area, after the [AreaChanged] that counts it. */
    class Joined(val sender: LiveSender) : LiveStreamEvent

    /** A LIVE_MESSAGE. [sentAtMs] is the signed send time, by the sender's clock. */
    class Message(
        val sender: LiveSender,
        val messageId: ByteArray,
        val text: String,
        val replyTo: ByteArray?,
        val sentAtMs: Long,
    ) : LiveStreamEvent
}

/** From the sender's signed ANNOUNCE: [fingerprint] is the 16 bytes people see (ADR-018). */
class LiveSender(val peer: PeerId, val fingerprint: ByteArray, val nickname: String)
