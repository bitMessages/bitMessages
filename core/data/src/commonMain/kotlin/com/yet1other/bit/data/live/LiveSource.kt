package com.yet1other.bit.data.live

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The seam between the Live area's storage ([DefaultLiveRepository]) and the mesh. `core:messaging` will provide
 * the real source (M3 1.2 and 1.3: ANNOUNCE and LIVE_MESSAGE, signed and verified); until then
 * [NoLiveSource] is bound: never in an area, nothing received, nothing sent.
 *
 * What the repository expects from an implementation:
 * - [inArea] is the number of other phones in the area now (phase 1: direct Ready links whose peer announced).
 *   A change of [inArea] is emitted before any [incoming] that depends on it (a message of a peer arrives after
 *   the count that includes that peer).
 * - [incoming] carries only packets whose signature checked out against the sender's announced signing key, inside
 *   the 15-minute window, after dedup; never this phone's own broadcasts.
 * - [broadcast] signs and hands the message to every Ready link; true when at least one link took it.
 */
interface LiveSource {
    val inArea: StateFlow<Int>

    val incoming: Flow<LiveIncoming>

    suspend fun broadcast(message: LiveOutgoing): Boolean
}

/**
 * Starts recording the Live area: what the [LiveSource] receives, the left-the-area lines and the retention sweep.
 * Started with the mesh runtime (`DefaultIdentityRepository`), so packets that arrive before any screen asks for
 * the Live area are kept. Idempotent.
 */
interface LiveRecording {
    fun start()
}

/** Who sent a Live packet, from their signed ANNOUNCE: [fingerprint] (16 B) and the announced nickname. */
class LiveSender(val fingerprint: ByteArray, val nickname: String)

sealed interface LiveIncoming {
    val sender: LiveSender

    /** A LIVE_MESSAGE: [messageId] (16 B), text (≤ 500 B UTF-8), [replyTo] (16 B or null), the signed send time. */
    class Message(
        override val sender: LiveSender,
        val messageId: ByteArray,
        val text: String,
        val replyTo: ByteArray?,
        val sentAtMs: Long,
    ) : LiveIncoming

    /** The first announce from [sender] after they were out of the area ("Alex joined the area"). */
    class Joined(override val sender: LiveSender) : LiveIncoming
}

/** A LIVE_MESSAGE of this phone, to sign and broadcast. */
class LiveOutgoing(
    val messageId: ByteArray,
    val text: String,
    val replyTo: ByteArray?,
    val sentAtMs: Long,
)

/** The source until `core:messaging` has one: out of the area, so Send stays off. */
@Inject
internal class NoLiveSource : LiveSource {
    override val inArea: StateFlow<Int> = MutableStateFlow(0).asStateFlow()

    override val incoming: Flow<LiveIncoming> = emptyFlow()

    override suspend fun broadcast(message: LiveOutgoing): Boolean = false
}
