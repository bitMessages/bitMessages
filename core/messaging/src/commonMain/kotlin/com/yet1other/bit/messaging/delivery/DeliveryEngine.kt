package com.yet1other.bit.messaging.delivery

import com.yet1other.bit.common.Log
import com.yet1other.bit.common.state.ActorStateOwner
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.StateOwner
import com.yet1other.bit.common.state.Timers
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.database.failure.UntilStored
import com.yet1other.bit.database.failure.databaseCall
import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.database.message.MessageStatus
import com.yet1other.bit.messaging.MessageId
import com.yet1other.bit.messaging.inner.InnerPayload
import com.yet1other.bit.protocol.SessionLayer
import com.yet1other.bit.protocol.SessionSendResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * The single owner of delivery state (architecture §2.5): [DeliveryReducer] in an [ActorStateOwner].
 * Transmits run one at a time on a worker (load the row, encode, hand to the session layer); persists run
 * one at a time on another, so the status writes of one message keep their order (Sent before Delivered).
 */
class DeliveryEngine(
    private val scope: CoroutineScope,
    private val session: SessionLayer,
    private val messages: MessageDao,
    private val clock: MonotonicClock,
    private val wall: WallClock,
    /** A message that was written before is transmitted again (the recovery timeline). */
    private val onResend: () -> Unit = {},
) : StateOwner<DeliveryState, DeliveryEvent> {

    private val transmits = Channel<DeliveryEffect.Transmit>(Channel.UNLIMITED)
    private val persists = Channel<DeliveryEffect.Persist>(Channel.UNLIMITED)

    /** One the database failed is written later: nothing brings an ack a second time, and an entry acked has left the state. */
    private val statuses = UntilStored<MessageId, DeliveryEffect.Persist>(scope, "store a delivery state") { _, effect -> persist(effect) }
    private val timers = Timers<DeliveryTimer>(scope, clock) { offer(DeliveryEvent.Timer(it)) }

    private val owner = ActorStateOwner(
        scope = scope,
        initial = DeliveryState(),
        reducer = DeliveryReducer(),
        onDrop = { Log.w(TAG, "inbox full, dropped ${it::class.simpleName}") },
        interpret = ::interpret,
    )

    override val state: StateFlow<DeliveryState> = owner.state

    override fun offer(event: DeliveryEvent): Boolean = owner.offer(event)

    init {
        scope.launch { for (t in transmits) transmit(t) }
        scope.launch { for (p in persists) statuses.put(p.id, p) }
    }

    private fun interpret(effect: DeliveryEffect) {
        when (effect) {
            is DeliveryEffect.Transmit -> transmits.trySend(effect)
            is DeliveryEffect.Persist -> persists.trySend(effect)
            is DeliveryEffect.StartTimer -> timers.start(effect.timer, clock.nowMs() + effect.delayMs)
            is DeliveryEffect.CancelTimer -> timers.cancel(effect.timer)
            is DeliveryEffect.Doubt -> session.doubt(effect.to)
        }
    }

    private suspend fun transmit(effect: DeliveryEffect.Transmit) {
        val resend = (state.value.entries[effect.id]?.attempts ?: 0) > 0
        // An event first: a voice note is a message row too, but goes as its stored payload.
        val inner = databaseCall("read a message to send") { encodeEvent(effect) ?: encodeMessage(effect.id) }.getOrElse {
            // Not a missing message: the same short wait as for a full queue, then it is read again.
            offer(DeliveryEvent.Transmitted(effect.id, SessionSendResult.Backpressure))
            return
        }
        if (inner === NOT_NOW) return
        if (inner == null) {
            offer(DeliveryEvent.Transmitted(effect.id, SessionSendResult.NoRoute))
            return
        }
        val result = session.send(effect.to, inner)
        if (resend && result is SessionSendResult.Sent) onResend()
        offer(DeliveryEvent.Transmitted(effect.id, result))
    }

    private suspend fun encodeMessage(id: MessageId): ByteArray? {
        val row = messages.outgoingForSend(id.toBytes()) ?: return null
        return InnerPayload.encode(
            InnerPayload.PrivateMessage(
                messageId = id,
                senderSeq = row.sender_seq,
                sentAtMs = row.sent_at,
                text = row.body,
                replyTo = row.reply_to?.let(MessageId::of),
            ),
        )
    }

    /**
     * An event entry (a reaction set, a delete, a read mark, a voice note and its parts): its stored payload, sent only to a peer that announced
     * the feature in its handshake. For any other peer it is parked until the peer's next session.
     */
    private suspend fun encodeEvent(effect: DeliveryEffect.Transmit): ByteArray? {
        val payload = messages.eventToSend(effect.id.toBytes())?.payload ?: return null
        val feature = InnerPayload.featureOf(payload) ?: return null
        if (session.capabilities.value[effect.to]?.has(feature) != true) {
            offer(DeliveryEvent.Parked(effect.id))
            return NOT_NOW
        }
        return payload
    }

    private suspend fun persist(effect: DeliveryEffect.Persist) {
        val id = effect.id.toBytes()
        when (effect.status) {
            DeliveryStatus.Queued -> messages.markPending(id, MessageStatus.QUEUED)
            DeliveryStatus.Sending -> effect.packetId?.let { messages.markInFlight(id, it) }
                ?: messages.markPending(id, MessageStatus.SENDING)
            DeliveryStatus.Sent -> messages.markSent(id)
            DeliveryStatus.Delivered -> messages.markDelivered(id, wall.nowEpochMs())
        }
    }

    private companion object {
        const val TAG = "Delivery"

        /** [encodeEvent] already answered the transmit (the peer lacks the feature). */
        val NOT_NOW = ByteArray(0)
    }
}
