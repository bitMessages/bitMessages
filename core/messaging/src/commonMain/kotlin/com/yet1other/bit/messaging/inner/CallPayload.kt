package com.yet1other.bit.messaging.inner

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.malformed
import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.mesh.wire.Tlv
import com.yet1other.bit.transport.PeerId

/**
 * How two phones agree on a call and end it (ADR-047 §3), only over the proven link between them: never stored, never
 * sent again, as [InnerPayload.Typing]. [talkId] is random and names the sound of this call in the packets beside the
 * session. None of them prints what it has.
 */
sealed interface CallPayload : InnerPayload {
    val talkId: Long

    /** Zeroes the key in one that came in and was refused or dropped. */
    fun forgetKey() = Unit

    /**
     * [key] encrypts what the caller will say. Whoever takes it over zeroes it. [groupCall]: the caller wants to join
     * this call of a group, which the other phone hosts (ADR-065); null: a call between the two.
     */
    class Offer(
        override val talkId: Long,
        val key: ByteArray,
        val codec: Int = CODEC_OPUS,
        val groupCall: Long? = null,
    ) : CallPayload {
        override fun forgetKey() {
            key.fill(0)
        }
    }

    /** [key] encrypts what the answering phone will say: there exactly when it is [CallAnswer.Accepted]. */
    class Answer(override val talkId: Long, val answer: CallAnswer, val key: ByteArray? = null) : CallPayload {
        init {
            require((key != null) == (answer == CallAnswer.Accepted)) { "a key goes with Accepted only" }
        }

        override fun forgetKey() {
            key?.fill(0)
        }
    }

    class End(override val talkId: Long, val reason: CallEnd) : CallPayload

    /**
     * Who is in the call of a group, from its host to each of the others when somebody comes or goes. The number of a
     * place is the number of its bit in the sound packets that say who speaks.
     */
    class Places(override val talkId: Long, val people: Map<Int, PeerId>) : CallPayload {
        init {
            require(people.size <= CallLimits.GROUP_PEOPLE && people.keys.all { it in 0 until CallLimits.GROUP_PEOPLE })
        }
    }

    companion object {
        const val OFFER = 0x0B
        const val ANSWER = 0x0C
        const val END = 0x0D
        const val PLACES = 0x0F
        val CODES = setOf(OFFER, ANSWER, END, PLACES)

        const val KEY_SIZE = 32

        /** Opus, 30 bytes for each 20 ms. */
        const val CODEC_OPUS = 1

        private const val T_TALK = 0x81
        private const val T_KEY = 0x82
        private const val T_CODEC = 0x83
        private const val T_GROUP_CALL = 0x84
        private const val T_RESULT = 0x82
        private const val T_ANSWER_KEY = 0x03
        private const val T_REASON = 0x82
        private const val T_PEOPLE = 0x82

        /** The number of the place, and who has it. */
        private const val PLACE_SIZE = 1 + PeerId.SIZE

        private val offerLimits = mapOf(T_TALK to 8, T_KEY to KEY_SIZE, T_CODEC to 1, T_GROUP_CALL to 8)
        private val answerLimits = mapOf(T_TALK to 8, T_RESULT to 1, T_ANSWER_KEY to KEY_SIZE)
        private val endLimits = mapOf(T_TALK to 8, T_REASON to 1)
        private val placesLimits = mapOf(T_TALK to 8, T_PEOPLE to CallLimits.GROUP_PEOPLE * PLACE_SIZE)

        /** Where the key is in an encoded payload; null: it has none, or is broken. */
        internal fun keyAt(bytes: ByteArray): Int? =
            when (bytes.firstOrNull()?.toInt()) {
                OFFER -> KeyInPayload.at(bytes, T_KEY)
                ANSWER -> KeyInPayload.at(bytes, T_ANSWER_KEY)
                else -> null
            }

        /** Zeroes an encoded payload that can have a key in it, also a broken one. */
        internal fun forget(bytes: ByteArray) {
            if (bytes.firstOrNull()?.toInt().let { it == OFFER || it == ANSWER }) bytes.fill(0)
        }

        internal fun encode(payload: CallPayload): ByteArray {
            val tlv = Tlv.Writer().put(T_TALK, payload.talkId.toBytes())
            var key: ByteArray? = null
            val code =
                when (payload) {
                    is Offer -> {
                        key = payload.key
                        tlv.put(T_KEY, ByteArray(KEY_SIZE)).put(T_CODEC, byteArrayOf(payload.codec.toByte()))
                        payload.groupCall?.let { tlv.put(T_GROUP_CALL, it.toBytes()) }
                        OFFER
                    }
                    is Answer -> {
                        key = payload.key
                        tlv.put(T_RESULT, byteArrayOf(payload.answer.code))
                        if (key != null) tlv.put(T_ANSWER_KEY, ByteArray(KEY_SIZE))
                        ANSWER
                    }
                    is End -> {
                        tlv.put(T_REASON, byteArrayOf(payload.reason.code))
                        END
                    }
                    is Places -> {
                        val people = payload.people.entries.sortedBy { it.key }
                        tlv.put(
                            T_PEOPLE,
                            people.fold(ByteArray(0)) { all, (place, peer) -> all + place.toByte() + peer.toBytes() },
                        )
                        PLACES
                    }
                }
            val bytes = byteArrayOf(code.toByte()) + tlv.toByteArray()
            // Not through the buffers, which go back to a pool with what was in them.
            key?.copyInto(bytes, checkNotNull(keyAt(bytes)))
            return bytes
        }

        /** [fields]: the bytes after [code], and the [key] that was in them. */
        internal fun decode(code: Int, fields: ByteArray, key: ByteArray?): CallPayload =
            when (code) {
                OFFER -> {
                    val all = read(fields, offerLimits)
                    all.exact(T_KEY, KEY_SIZE)
                    val groupCall = if (T_GROUP_CALL in all) all.exact(T_GROUP_CALL, 8).readLongAt(0) else null
                    Offer(all.talkId(), key ?: malformed("key"), all.exact(T_CODEC, 1)[0].toInt() and 0xFF, groupCall)
                }
                ANSWER -> {
                    val all = read(fields, answerLimits)
                    val answer = CallAnswer.of(all.exact(T_RESULT, 1)[0])
                    if ((answer == CallAnswer.Accepted) != (key != null)) malformed("key")
                    Answer(all.talkId(), answer, key)
                }
                END -> {
                    val all = read(fields, endLimits)
                    End(all.talkId(), CallEnd.of(all.exact(T_REASON, 1)[0]))
                }
                PLACES -> {
                    val all = read(fields, placesLimits)
                    Places(all.talkId(), people(all[T_PEOPLE] ?: malformed("no people")))
                }
                else -> malformed("call payload")
            }

        private fun people(bytes: ByteArray): Map<Int, PeerId> {
            if (bytes.size % PLACE_SIZE != 0) malformed("places")
            val people = LinkedHashMap<Int, PeerId>()
            for (at in bytes.indices step PLACE_SIZE) {
                val place = bytes[at].toInt()
                if (place !in 0 until CallLimits.GROUP_PEOPLE) malformed("place")
                val peer = PeerId.of(bytes.copyOfRange(at + 1, at + PLACE_SIZE))
                if (people.put(place, peer) != null) malformed("a place twice")
            }
            if (people.values.toSet().size != people.size) malformed("a person twice")
            return people
        }

        private fun Map<Int, ByteArray>.talkId(): Long = exact(T_TALK, 8).readLongAt(0)

        private fun read(bytes: ByteArray, limits: Map<Int, Int>): Map<Int, ByteArray> =
            when (val decoded = Tlv.decode(bytes, limits)) {
                is Decoded.Ok -> decoded.value
                is Decoded.Malformed -> malformed(decoded.reason)
            }

        private fun Map<Int, ByteArray>.exact(type: Int, size: Int): ByteArray =
            this[type]?.takeIf { it.size == size } ?: malformed("tlv $type")
    }
}
