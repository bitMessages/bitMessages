package com.yet1other.bit.messaging

import com.yet1other.bit.messaging.model.LiveAround
import com.yet1other.bit.messaging.model.LiveStreamEvent
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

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
     * A busy collector never holds up the mesh: events wait for it in one bounded queue. At most 256 texts wait, at
     * most 32 of one sender; a new text over that is dropped and counted (`Diagnostics.liveTextsDropped`), which a Live
     * text allows (no retry, ADR-011). [LiveStreamEvent.AreaChanged] and [LiveStreamEvent.Joined] are never dropped.
     * Only when more than 256 comings and goings wait are those of one peer between two texts merged to their result,
     * and the counts still fit each other. Not replayed: collect it before [MeshRuntime.start], undispatched, with
     * nothing in between that launches (`buffer`, `flowOn`, `shareIn`); events without a collector are lost.
     */
    val events: SharedFlow<LiveStreamEvent>

    /** What this phone reaches now, for the user to see. Beside [events], which may still wait for their collector. */
    val around: StateFlow<LiveAround>

    /**
     * Signs a message and queues it on every Ready link. False when no link took it or the runtime does not run: it is
     * not sent later. The mesh stamps the signed send time. [messageId] and [replyTo] are 16 B, [text] is 1..500 B of
     * UTF-8 (`LiveText.normalize`); anything else throws [IllegalArgumentException].
     */
    suspend fun broadcast(messageId: ByteArray, text: String, replyTo: ByteArray? = null): Boolean
}
