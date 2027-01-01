package com.yet1other.bit.mesh.live

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.common.call.ReplayWindow
import com.yet1other.bit.mesh.RelayLimits
import com.yet1other.bit.mesh.TokenBucket
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId

/** A talk that this phone heard the start of ([start], encoded: [frame]), or its own. */
internal class KnownTalk(
    val id: Long,
    val start: MeshPacket,
    val frame: ByteArray,
    /** Of the speaker; null: this phone speaks. */
    val signingKey: ByteArray?,
    val sinceMs: Long,
    var untilMs: Long,
    private val knowsCodec: Boolean = true,
) {
    val speaker: PeerId = start.sender
    val isMine: Boolean = signingKey == null

    /** The neighbors that handed us the start, the first one first, and how many phones are between. */
    val sources = LinkedHashMap<PeerId, Int>()

    /** The links that asked us for the sound. */
    val wants = LinkedHashSet<LinkId>()
    val window = ReplayWindow()
    val share =
        TokenBucket(RelayLimits.Rate(CallLimits.LIVE_PACKETS_PER_SECOND, CallLimits.LIVE_PACKETS_BURST), sinceMs)

    /** Another talk goes first. Its speaker stops when he knows. */
    var isBeaten = false

    /** Our own: the number of the next packet. */
    var next = 0

    private val hops: Int
        get() = sources.values.minOrNull() ?: 0

    val inReach: Boolean
        get() = isMine || knowsCodec && hops < CallLimits.LIVE_HOPS

    /** The phone that gets the sound from us is still in reach. */
    val canGoOn: Boolean
        get() = isMine || hops + 1 < CallLimits.LIVE_HOPS

    fun shown() = LiveTalk(id, speaker, isMine, sinceMs, untilMs, inReach)
}
