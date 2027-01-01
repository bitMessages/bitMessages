package com.yet1other.bit.messaging.call

import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.messaging.call.sound.TalkCipher
import com.yet1other.bit.messaging.inner.CallPayload
import com.yet1other.bit.transport.PeerId

/**
 * The keys of the legs that have no sound yet: each phone draws its own (ADR-065). They leave with [cipher] or are
 * zeroed with [drop]. Used by one coroutine at a time.
 */
internal class LegKeys(private val random: RandomBytes) {
    private class Pair(var own: ByteArray? = null, var their: ByteArray? = null) {
        fun forget() {
            own?.fill(0)
            their?.fill(0)
        }
    }

    private val pairs = HashMap<TalkLeg, Pair>()

    /** This phone's key of a leg. Null: it has one, so the leg was taken already. */
    fun drawn(leg: TalkLeg): ByteArray? {
        val kept = pairs.getOrPut(leg, ::Pair)
        if (kept.own != null) return null
        return random.next(CallPayload.KEY_SIZE).also { kept.own = it }
    }

    /** [key] is of the other phone, and belongs to this object from now on. */
    fun keep(leg: TalkLeg, key: TalkKey) {
        val kept = pairs.getOrPut(leg, ::Pair)
        if (kept.their == null) kept.their = key.bytes else key.forget()
    }

    fun drop(leg: TalkLeg) {
        pairs.remove(leg)?.forget()
    }

    /** Takes both keys of the leg along. Null: one is missing, or [self] is, and the other is zeroed. */
    fun cipher(leg: TalkLeg, self: PeerId?): TalkCipher? {
        val kept = pairs.remove(leg)
        val own = kept?.own
        val their = kept?.their
        if (own == null || their == null || self == null) {
            kept?.forget()
            return null
        }
        return TalkCipher(leg.talkId, self, leg.peer, own, their)
    }
}
