package com.yet1other.bit.messaging.group

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.decodeTotal
import com.yet1other.bit.common.bytes.malformed
import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.common.bytes.rest
import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.common.bytes.u8
import com.yet1other.bit.crypto.ChaChaPoly
import com.yet1other.bit.crypto.group.ChainKey
import com.yet1other.bit.crypto.group.GroupChain
import com.yet1other.bit.crypto.group.GroupOuter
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

    /** A kind of a later version. [shown]: it is content, for "needs update". */
    class Unknown(val shown: Boolean, override val skipped: Int) : GroupInner

    companion object {
        private const val TEXT = 0x01
        private const val JOINED = 0x81
        private const val LEFT = 0x82
        private const val HAVE = 0x83
        private const val T_SENT_AT = 0x81
        private const val T_TEXT = 0x82
        private const val T_REPLY_TO = 0x03
        private const val T_PART = 0x04
        private const val T_SKIPPED = 0x06
        private const val T_ENTRIES = 0x81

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

/** The masked part of the packet. [lacks]: who a repeat is for, up to [MAX_LACKS]. */
internal class GroupHead(val chain: GroupChain, val counter: Long, val lacks: List<Int> = emptyList()) {
    init {
        require(counter in 1..ChainKey.MAX_COUNTER && lacks.size <= MAX_LACKS)
    }

    fun encode(): ByteArray =
        byteArrayOf(chain.code.toByte()) +
            u32(counter) +
            ByteArray(MAX_LACKS) { (lacks.getOrNull(it) ?: NOBODY).toByte() }

    companion object {
        const val MAX_LACKS = 7
        private const val NOBODY = 0xFF

        /** Null: a chain this version does not know, or no counter. */
        fun decode(bytes: ByteArray): GroupHead? {
            require(bytes.size == GroupOuter.HEAD_SIZE)
            val chain = GroupChain.of(bytes[0].toInt() and 0xFF) ?: return null
            val counter = bytes.u32At(1).takeIf { it > 0 } ?: return null
            return GroupHead(
                chain,
                counter,
                (5 until bytes.size).map { bytes[it].toInt() and 0xFF }.filter { it != NOBODY },
            )
        }
    }
}

/** What is encrypted: length(2), the inner bytes and zeros, so that the packet has one of three sizes. */
internal object GroupPadding {
    fun pad(inner: ByteArray): ByteArray {
        val size = GroupMessage.CIPHERTEXTS.map { it - ChaChaPoly.TAG_SIZE }.first { inner.size + 2 <= it }
        val out = ByteArray(size)
        out[0] = (inner.size shr 8).toByte()
        out[1] = inner.size.toByte()
        inner.copyInto(out, 2)
        return out
    }

    fun unpad(plaintext: ByteArray): ByteArray? {
        if (plaintext.size < 2) return null
        val size = ((plaintext[0].toInt() and 0xFF) shl 8) or (plaintext[1].toInt() and 0xFF)
        return if (size <= plaintext.size - 2) plaintext.copyOfRange(2, 2 + size) else null
    }
}
