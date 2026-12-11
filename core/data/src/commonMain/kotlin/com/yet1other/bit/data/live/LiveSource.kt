package com.yet1other.bit.data.live

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The app's internal port between the Live area's storage ([DefaultLiveRepository]) and the mesh. It stays in
 * `core:data`: `core:messaging` (M3 1.3) exposes an ordered live stream and a broadcast in its own types, and an
 * adapter here implements this interface over them (`core:data` already depends on `core:messaging`, so there is no
 * cycle). Until then [NoLiveSource] is bound: never in an area, nothing received, nothing sent.
 *
 * What the repository expects from an implementation:
 * - [events] is ONE stream in arrival order: in-area changes and the packets received under them, so a message of
 *   a peer comes after the [LiveEvent.AreaChanged] that counts that peer. The repository records only from it.
 * - [events] carries only packets whose signature checked out against the sender's announced signing key, inside
 *   the 15-minute window, after dedup; never this phone's own broadcasts.
 * - [events] suspends its producer when the collector is busy and never drops an event: a dropped
 *   [LiveEvent.AreaChanged] leaves the count wrong until the next change, a dropped packet is lost. So no
 *   `SharedFlow` with `BufferOverflow.DROP_OLDEST`/`DROP_LATEST`, no `conflate`.
 * - [LiveRecording.start] collects [events] undispatched, so it is subscribed when it returns, before the mesh
 *   starts. That holds only if nothing between the hot source and the collect launches a coroutine: no `buffer`,
 *   `flowOn`, `channelFlow` or `shareIn` with a lazy start in the adapter (re-review R3). Plain `map`/`filter` over a
 *   `SharedFlow` are fine.
 * - The adapter carries the `startReturnsSubscribedToTheSource` test from `DefaultLiveRepositoryTest`, run against
 *   its real stream.
 * - [broadcast] signs and hands the message to every Ready link; true when at least one link took it.
 */
interface LiveSource {
    val events: Flow<LiveEvent>

    suspend fun broadcast(message: LiveOutgoing): Boolean
}

/**
 * Starts recording the Live area: what the [LiveSource] receives, the left-the-area lines and the retention sweep.
 * Started with the mesh runtime (`DefaultIdentityRepository`), so packets that arrive before any screen asks for
 * the Live area are kept. Subscribed to [LiveSource.events] when it returns. Idempotent.
 */
interface LiveRecording {
    fun start()
}

/** Who sent a Live packet, from their signed ANNOUNCE: [fingerprint] (16 B) and the announced nickname. */
class LiveSender(val fingerprint: ByteArray, val nickname: String)

/** What the mesh reports, in arrival order. */
sealed interface LiveEvent {
    /** Other phones in the area now (phase 1: direct Ready links whose peer announced). */
    data class AreaChanged(val inArea: Int) : LiveEvent

    /** A packet from a peer. */
    sealed interface Received : LiveEvent {
        val sender: LiveSender
    }

    /** A LIVE_MESSAGE: [messageId] (16 B), text (≤ 500 B UTF-8), [replyTo] (16 B or null), the signed send time. */
    class Message(
        override val sender: LiveSender,
        val messageId: ByteArray,
        val text: String,
        val replyTo: ByteArray?,
        val sentAtMs: Long,
    ) : Received

    /** The first announce from [sender] after they were out of the area ("Alex joined the area"). */
    class Joined(override val sender: LiveSender) : Received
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
    override val events: Flow<LiveEvent> = emptyFlow()

    override suspend fun broadcast(message: LiveOutgoing): Boolean = false
}
