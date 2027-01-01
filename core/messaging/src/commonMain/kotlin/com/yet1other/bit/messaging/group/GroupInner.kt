package com.yet1other.bit.messaging.group

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.decodeTotal
import com.yet1other.bit.common.bytes.malformed
import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.common.bytes.rest
import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.common.bytes.u8
import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.crypto.ChaChaPoly
import com.yet1other.bit.mesh.wire.GroupMessage
import com.yet1other.bit.mesh.wire.Tlv
import com.yet1other.bit.mesh.wire.Tlv.readAll

/**
 * What a GROUP_MESSAGE has inside (docs/architecture/05-group-packets.md §1): a kind byte, then TLV. [skipped]: so many
 * counters before this one were never used. Kinds from 0x80 on show nothing.
 */
internal sealed interface GroupInner {
    val skipped: Int

    /** One of [count] parts of a text; [sentAtMs] and [replyTo] are in part 0 only. [body]: cut between bytes. */
    class Text(
        val body: ByteArray,
        val index: Int,
        val count: Int,
        val sentAtMs: Long?,
        val replyTo: ByteArray?,
        override val skipped: Int,
    ) : GroupInner

    class Joined(val sentAtMs: Long, override val skipped: Int = 0) : GroupInner

    class Left(val sentAtMs: Long, override val skipped: Int = 0) : GroupInner

    /** "What I have", on the state chain: for each author the counter up to which nothing is missing. */
    class Have(val counters: Map<Int, Long>) : GroupInner {
        override val skipped
            get() = 0
    }

    /**
     * The sender hosts a call in the group (ADR-065), on the state chain: said again while it goes on, never stored or
     * handed over. [people]: the members in it; nobody: it is over. [seconds]: how long it goes on.
     */
    class Call(val id: Long, val seconds: Long, val people: List<Int>) : GroupInner {
        override val skipped
            get() = 0
    }

    /** A kind of a later version. [shown]: it is content, for "needs update". */
    class Unknown(val shown: Boolean, override val skipped: Int) : GroupInner

    companion object {
        private const val TEXT = 0x01
        private const val JOINED = 0x81
        private const val LEFT = 0x82
        private const val HAVE = 0x83
        private const val CALL = 0x84
        private const val T_SENT_AT = 0x81
        private const val T_TEXT = 0x82
        private const val T_REPLY_TO = 0x03
        private const val T_PART = 0x04
        private const val T_SKIPPED = 0x06
        private const val T_ENTRIES = 0x81
        private const val T_CALL = 0x81
        private const val T_SECONDS = 0x82
        private const val T_PEOPLE = 0x83

        const val MAX_PARTS = 6
        const val MAX_TEXT_BYTES = 4_096

        /** 16 written ahead at a start, and what a member's HAVE may add (§3). */
        const val MAX_SKIPPED = 1_040

        /** What `inner` has room for in the biggest packet, after its two bytes of length. */
        val ROOM = GroupMessage.CIPHERTEXTS.last() - ChaChaPoly.TAG_SIZE - LENGTH
        private const val LENGTH = 2

        /** Everything of a text packet but the text itself. */
        private const val TEXT_AROUND = 1 + 10 + 18 + 4 + 4 + 3
        private val TEXT_ROOM = ROOM - TEXT_AROUND

        val MAX_HAVE = (ROOM - 4) / COUNTER_ENTRY

        private val textLimits = mapOf(T_SENT_AT to 8, T_TEXT to ROOM, T_REPLY_TO to 16, T_PART to 2, T_SKIPPED to 2)
        private val eventLimits = mapOf(T_SENT_AT to 8, T_SKIPPED to 2)
        private val haveLimits = mapOf(T_ENTRIES to ROOM)
        private val callLimits = mapOf(T_CALL to 8, T_SECONDS to 4, T_PEOPLE to CallLimits.GROUP_PEOPLE)

        /** The packets of a text of 1..[MAX_TEXT_BYTES] B, in the order of their counters. */
        fun text(text: String, sentAtMs: Long, replyTo: ByteArray?, skipped: Int): List<ByteArray> {
            val bytes = text.encodeToByteArray()
            require(bytes.size in 1..MAX_TEXT_BYTES)
            val parts = bytes.indices.step(TEXT_ROOM).map { bytes.copyOfRange(it, minOf(it + TEXT_ROOM, bytes.size)) }
            return parts.mapIndexed { index, body ->
                encode(
                    Text(
                        body,
                        index,
                        parts.size,
                        sentAtMs.takeIf { index == 0 },
                        replyTo.takeIf { index == 0 },
                        if (index == 0) skipped else 0,
                    ),
                )
            }
        }

        fun encode(inner: GroupInner): ByteArray {
            val tlv = Tlv.Writer()
            val kind =
                when (inner) {
                    is Text -> {
                        inner.sentAtMs?.let { tlv.put(T_SENT_AT, it.toBytes()) }
                        tlv.put(T_TEXT, inner.body)
                        inner.replyTo?.let { tlv.put(T_REPLY_TO, it) }
                        if (inner.count > 1) tlv.put(T_PART, byteArrayOf(inner.index.toByte(), inner.count.toByte()))
                        TEXT
                    }
                    is Joined -> JOINED.also { tlv.put(T_SENT_AT, inner.sentAtMs.toBytes()) }
                    is Left -> LEFT.also { tlv.put(T_SENT_AT, inner.sentAtMs.toBytes()) }
                    is Have -> HAVE.also { tlv.put(T_ENTRIES, encodeCounters(inner.counters)) }
                    is Call -> {
                        tlv.put(T_CALL, inner.id.toBytes()).put(T_SECONDS, u32(inner.seconds))
                        tlv.put(T_PEOPLE, ByteArray(inner.people.size) { inner.people[it].toByte() })
                        CALL
                    }
                    is Unknown -> error("never sent")
                }
            if (inner.skipped > 0)
                tlv.put(T_SKIPPED, byteArrayOf((inner.skipped shr 8).toByte(), inner.skipped.toByte()))
            return byteArrayOf(kind.toByte()) + tlv.toByteArray()
        }

        fun decode(bytes: ByteArray): Decoded<GroupInner> =
            decodeTotal(bytes) {
                when (val kind = u8("kind")) {
                    TEXT -> {
                        val fields = readAll(textLimits)
                        val body = fields[T_TEXT] ?: malformed("no text")
                        if (body.isEmpty()) malformed("empty text")
                        val part =
                            fields[T_PART]?.also {
                                if (it.size != 2 || it[1] !in 2..MAX_PARTS || it[0] !in 0 until it[1]) malformed("part")
                            }
                        val sentAt = fields[T_SENT_AT]?.also { if (it.size != 8) malformed("sentAt") }?.readLongAt()
                        val index = part?.get(0)?.toInt() ?: 0
                        if ((sentAt != null) != (index == 0)) malformed("sentAt is in the first part")
                        val replyTo = fields[T_REPLY_TO]?.also { if (it.size != 16 || index != 0) malformed("replyTo") }
                        Text(body, index, part?.get(1)?.toInt() ?: 1, sentAt, replyTo, fields.skipped())
                    }
                    JOINED,
                    LEFT -> {
                        val fields = readAll(eventLimits)
                        val sentAt = fields[T_SENT_AT]?.takeIf { it.size == 8 }?.readLongAt() ?: malformed("sentAt")
                        if (kind == JOINED) Joined(sentAt, fields.skipped()) else Left(sentAt, fields.skipped())
                    }
                    HAVE -> Have(decodeCounters(readAll(haveLimits)[T_ENTRIES] ?: malformed("no entries")))
                    CALL -> call(readAll(callLimits))
                    else -> {
                        // Its other fields are of the later version, critical ones too.
                        val skipped =
                            (Tlv.decode(
                                    bytes.copyOfRange(1, bytes.size),
                                    mapOf(T_SKIPPED to 2) + (0x80..0xFF).associateWith { Tlv.MAX_LENGTH },
                                ) as? Decoded.Ok)
                                ?.value
                                ?.skipped() ?: 0
                        rest()
                        Unknown(shown = kind < 0x80, skipped)
                    }
                }
            }

        private fun call(fields: Map<Int, ByteArray>): Call {
            val id = fields[T_CALL]?.takeIf { it.size == 8 }?.readLongAt() ?: malformed("call")
            val seconds = fields[T_SECONDS]?.takeIf { it.size == 4 }?.u32At(0) ?: malformed("seconds")
            val people = fields[T_PEOPLE]?.map { it.toInt() and 0xFF } ?: malformed("no people")
            if (people.toSet().size != people.size) malformed("a person twice")
            return Call(id, seconds, people)
        }

        private fun Map<Int, ByteArray>.skipped(): Int {
            val bytes = this[T_SKIPPED] ?: return 0
            if (bytes.size != 2) malformed("skipped")
            return (((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)).also {
                if (it !in 1..MAX_SKIPPED) malformed("skipped")
            }
        }
    }
}

private const val COUNTER_ENTRY = 5

/** index(1) counter(4) for each. */
internal fun encodeCounters(counters: Map<Int, Long>): ByteArray =
    counters.entries.fold(ByteArray(0)) { all, (index, counter) -> all + index.toByte() + u32(counter) }

internal fun decodeCounters(bytes: ByteArray): Map<Int, Long> {
    if (bytes.size % COUNTER_ENTRY != 0) malformed("entries")
    val counters = LinkedHashMap<Int, Long>()
    for (at in bytes.indices step COUNTER_ENTRY) {
        val index = bytes[at].toInt() and 0xFF
        if (counters.put(index, bytes.u32At(at + 1)) != null) malformed("an author twice")
    }
    return counters
}

internal fun u32(value: Long) = ByteArray(4) { (value ushr (24 - 8 * it)).toByte() }

internal fun ByteArray.u32At(at: Int): Long =
    (0 until 4).fold(0L) { value, i -> (value shl 8) or (this[at + i].toLong() and 0xFF) }
