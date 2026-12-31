package com.yet1other.bit.messaging.inner

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.bytes
import com.yet1other.bit.common.bytes.decodeTotal
import com.yet1other.bit.common.bytes.malformed
import com.yet1other.bit.common.bytes.u16
import com.yet1other.bit.common.bytes.u8
import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.crypto.Sha256
import com.yet1other.bit.crypto.group.GroupEpochKeys
import com.yet1other.bit.crypto.group.GroupIds
import com.yet1other.bit.database.group.model.GroupPerson
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.mesh.wire.MeshPacket
import com.yet1other.bit.mesh.wire.Tlv
import com.yet1other.bit.messaging.group.GroupList
import com.yet1other.bit.messaging.group.GroupList.Companion.people
import com.yet1other.bit.messaging.group.decodeCounters
import com.yet1other.bit.messaging.group.encodeCounters
import com.yet1other.bit.messaging.group.u32
import com.yet1other.bit.messaging.group.u32At
import com.yet1other.bit.messaging.model.MessageId
import kotlinx.io.Buffer
import kotlinx.io.readByteArray

/**
 * Between two members of a group, inside their session (docs/architecture/05-group-packets.md §5). None of them prints
 * what it has.
 */
sealed interface GroupPayload : InnerPayload {

    /** Zeroes the key of an epoch in one that came in, when it was taken over, refused or dropped. */
    fun forgetKey() = Unit

    /**
     * The whole list and the key of the epoch, from the creator. Asks Join or Decline, unless this phone is in the
     * group.
     */
    class Invite(
        val eventId: MessageId,
        val nonce: ByteArray,
        val revision: Long,
        val epoch: Long,
        val name: String,
        val avatar: Int,
        val key: ByteArray,
        val people: List<GroupPerson>,
        val signature: ByteArray,
        /** The indices of who has joined. */
        val joined: Set<Int>,
    ) : GroupPayload {
        override fun forgetKey() {
            key.fill(0)
        }
    }

    /**
     * A newer list as the difference to revision [base]. Without [base] and [key]: you are out. [key] only for a new
     * epoch, [name] and [avatar] only when they may be new.
     */
    class KeyUpdate(
        val eventId: MessageId,
        val groupId: ByteArray,
        val revision: Long,
        val epoch: Long,
        val keyCheck: ByteArray,
        val listHash: ByteArray,
        val signature: ByteArray,
        val base: Long? = null,
        val key: ByteArray? = null,
        val name: String? = null,
        val avatar: Int? = null,
        val added: List<GroupPerson> = emptyList(),
        val removed: Set<Int> = emptySet(),
        val joined: Set<Int> = emptySet(),
    ) : GroupPayload {
        override fun forgetKey() {
            key?.fill(0)
        }
    }

    /** What its sender has: epoch to author to counter. [answer]: send yours too. */
    class Inventory(val groupId: ByteArray, val answer: Boolean, val epochs: Map<Long, Map<Int, Long>>) : GroupPayload

    /** Whole GROUP_MESSAGE packets, as they went over the air. */
    class Data(val packets: List<ByteArray>) : GroupPayload

    /** To the creator. [revision]: the one this phone has. */
    class Answer(val eventId: MessageId, val groupId: ByteArray, val revision: Long, val declined: Boolean) :
        GroupPayload

    companion object {
        const val INVITE = 0x30
        const val KEY_UPDATE = 0x31
        const val INVENTORY = 0x32
        const val DATA = 0x33
        const val ANSWER = 0x34
        val CODES = INVITE..ANSWER

        const val MAX_EPOCHS = 8

        /** Of packets in one SYNC_DATA. */
        const val MAX_DATA_BYTES = 8_192

        private const val T_EVENT = 0x81
        private const val T_GROUP = 0x82
        private const val T_NUMBERS = 0x83
        private const val T_NAME = 0x84
        private const val T_KEY = 0x85
        private const val T_PEOPLE = 0x86
        private const val T_MORE_PEOPLE = 0x07
        private const val T_SIGNATURE = 0x88
        private const val T_JOINED = 0x09
        private const val T_AVATAR = 0x8A
        private const val T_KEY_CHECK = 0x84
        private const val T_LIST_HASH = 0x85
        private const val T_UPDATE_SIGNATURE = 0x86
        private const val T_BASE = 0x07
        private const val T_NEW_KEY = 0x08
        private const val T_NEW_NAME = 0x09
        private const val T_ADDED = 0x0A
        private const val T_REMOVED = 0x0B
        private const val T_UPDATE_JOINED = 0x0C
        private const val T_NEW_AVATAR = 0x0D
        private const val T_SYNC_GROUP = 0x81
        private const val T_FLAGS = 0x82
        private const val T_EPOCHS = 0x83
        private const val T_PACKETS = 0x81
        private const val T_ANSWER = 0x84
        private const val DECLINED: Byte = 1
        private const val WHOLE_LIST: Byte = 2

        private const val PEOPLE_IN_ONE = 128
        private const val PEOPLE_BYTES = PEOPLE_IN_ONE * GroupList.MAX_ENTRY
        private const val INDICES = GroupLimits.MAX_LIST
        private const val BITMAP = 32
        private const val EPOCHS_BYTES = MAX_EPOCHS * (5 + 5 * GroupLimits.MAX_LIST)

        private val inviteLimits =
            mapOf(
                T_EVENT to 16,
                T_GROUP to GroupIds.NONCE_SIZE,
                T_NUMBERS to 8,
                T_NAME to GroupLimits.MAX_NAME_BYTES,
                T_KEY to GroupEpochKeys.KEY_SIZE,
                T_PEOPLE to PEOPLE_BYTES,
                T_MORE_PEOPLE to PEOPLE_BYTES,
                T_SIGNATURE to Ed25519.SIGNATURE_SIZE,
                T_JOINED to BITMAP,
                T_AVATAR to GroupList.AVATAR_SIZE,
            )
        private val updateLimits =
            mapOf(
                T_EVENT to 16,
                T_GROUP to 16,
                T_NUMBERS to 8,
                T_KEY_CHECK to GroupEpochKeys.KEY_CHECK_SIZE,
                T_LIST_HASH to Sha256.SIZE,
                T_UPDATE_SIGNATURE to Ed25519.SIGNATURE_SIZE,
                T_BASE to 4,
                T_NEW_KEY to GroupEpochKeys.KEY_SIZE,
                T_NEW_NAME to GroupLimits.MAX_NAME_BYTES,
                T_ADDED to PEOPLE_BYTES,
                T_REMOVED to INDICES,
                T_UPDATE_JOINED to BITMAP,
                T_NEW_AVATAR to GroupList.AVATAR_SIZE,
            )
        private val inventoryLimits = mapOf(T_SYNC_GROUP to 16, T_FLAGS to 1, T_EPOCHS to EPOCHS_BYTES)
        private val dataLimits = mapOf(T_PACKETS to MAX_DATA_BYTES)
        private val answerLimits = mapOf(T_EVENT to 16, T_GROUP to 16, T_NUMBERS to 4, T_ANSWER to 1)

        /** Above this many the change does not fit an update: the whole list goes. */
        const val MAX_ADDED = PEOPLE_IN_ONE

        /** Where the key of an epoch is in an encoded payload; null: it has none, or is broken. */
        private fun keyAt(bytes: ByteArray): Int? {
            fun at(index: Int) = bytes[index].toInt() and 0xFF
            val key =
                when (bytes.firstOrNull()?.toInt()) {
                    INVITE -> T_KEY
                    KEY_UPDATE -> T_NEW_KEY
                    else -> return null
                }
            var next = 1
            while (next + 2 < bytes.size) {
                val type = at(next)
                var length = at(next + 1)
                next += 2
                if (length and 0x80 != 0) length = (length and 0x7F) or (at(next++) shl 7)
                if (type == key) return next.takeIf { length == GroupEpochKeys.KEY_SIZE && next + length <= bytes.size }
                next += length
            }
            return null
        }

        /**
         * The key of an epoch out of an encoded payload, and the payload with zeros in its place: the buffers that
         * decode it go back to a pool with what was in them. Changes nothing in [bytes].
         */
        internal fun apart(bytes: ByteArray): Pair<ByteArray, ByteArray?> {
            val at = keyAt(bytes) ?: return bytes to null
            val key = bytes.copyOfRange(at, at + GroupEpochKeys.KEY_SIZE)
            return bytes.copyOf().also { it.fill(0, at, at + key.size) } to key
        }

        /** Zeroes an encoded payload that can have the key of an epoch in it, also a broken one. */
        internal fun forget(bytes: ByteArray) {
            if (bytes.firstOrNull()?.toInt().let { it == INVITE || it == KEY_UPDATE }) bytes.fill(0)
        }

        internal fun encode(payload: GroupPayload): ByteArray {
            val key = (payload as? Invite)?.key ?: (payload as? KeyUpdate)?.key
            val bytes = encodeAll(payload)
            // Not through the buffers, see [apart].
            key?.copyInto(bytes, checkNotNull(keyAt(bytes)))
            return bytes
        }

        /** With zeros as the key. */
        private fun encodeAll(payload: GroupPayload): ByteArray {
            val tlv = Tlv.Writer()
            val code =
                when (payload) {
                    is Invite -> {
                        tlv.put(T_EVENT, payload.eventId.toBytes())
                            .put(T_GROUP, payload.nonce)
                            .put(T_NUMBERS, u32(payload.revision) + u32(payload.epoch))
                            .put(T_NAME, payload.name.encodeToByteArray())
                            .put(T_KEY, ByteArray(payload.key.size))
                            .put(T_PEOPLE, GroupList.encode(payload.people.take(PEOPLE_IN_ONE)))
                        if (payload.people.size > PEOPLE_IN_ONE)
                            tlv.put(T_MORE_PEOPLE, GroupList.encode(payload.people.drop(PEOPLE_IN_ONE)))
                        tlv.put(T_SIGNATURE, payload.signature)
                            .put(T_JOINED, bitmap(payload.joined))
                            .put(T_AVATAR, GroupList.avatarBytes(payload.avatar))
                        INVITE
                    }
                    is KeyUpdate -> {
                        tlv.put(T_EVENT, payload.eventId.toBytes())
                            .put(T_GROUP, payload.groupId)
                            .put(T_NUMBERS, u32(payload.revision) + u32(payload.epoch))
                            .put(T_KEY_CHECK, payload.keyCheck)
                            .put(T_LIST_HASH, payload.listHash)
                            .put(T_UPDATE_SIGNATURE, payload.signature)
                        payload.base?.let { tlv.put(T_BASE, u32(it)) }
                        payload.key?.let { tlv.put(T_NEW_KEY, ByteArray(it.size)) }
                        payload.name?.let { tlv.put(T_NEW_NAME, it.encodeToByteArray()) }
                        if (payload.added.isNotEmpty()) tlv.put(T_ADDED, GroupList.encode(payload.added))
                        if (payload.removed.isNotEmpty())
                            tlv.put(T_REMOVED, payload.removed.map { it.toByte() }.toByteArray())
                        if (payload.joined.isNotEmpty()) tlv.put(T_UPDATE_JOINED, bitmap(payload.joined))
                        payload.avatar?.let { tlv.put(T_NEW_AVATAR, GroupList.avatarBytes(it)) }
                        KEY_UPDATE
                    }
                    is Inventory -> {
                        val epochs =
                            payload.epochs.entries.fold(ByteArray(0)) { all, (epoch, counters) ->
                                all + u32(epoch) + counters.size.toByte() + encodeCounters(counters)
                            }
                        tlv.put(T_SYNC_GROUP, payload.groupId)
                            .put(T_FLAGS, byteArrayOf(if (payload.answer) 1 else 0))
                            .put(T_EPOCHS, epochs)
                        INVENTORY
                    }
                    is Data -> {
                        val packets = Buffer()
                        payload.packets.forEach { packet ->
                            packets.writeShort(packet.size.toShort())
                            packets.write(packet)
                        }
                        tlv.put(T_PACKETS, packets.readByteArray())
                        DATA
                    }
                    is Answer -> {
                        tlv.put(T_EVENT, payload.eventId.toBytes())
                            .put(T_GROUP, payload.groupId)
                            .put(T_NUMBERS, u32(payload.revision))
                            .put(T_ANSWER, byteArrayOf(if (payload.declined) DECLINED else WHOLE_LIST))
                        ANSWER
                    }
                }
            return byteArrayOf(code.toByte()) + tlv.toByteArray()
        }

        /** [fields]: the bytes after [code], and the [key] that was in them ([apart]). */
        internal fun decode(code: Int, fields: ByteArray, key: ByteArray?): GroupPayload =
            when (code) {
                INVITE -> {
                    val all = read(fields, inviteLimits)
                    val more = all[T_MORE_PEOPLE]?.let(::people).orEmpty()
                    Invite(
                        eventId = MessageId.of(all.exact(T_EVENT, 16)),
                        nonce = all.exact(T_GROUP, GroupIds.NONCE_SIZE),
                        revision = all.exact(T_NUMBERS, 8).u32At(0),
                        epoch = all.exact(T_NUMBERS, 8).u32At(4),
                        name = name(all[T_NAME] ?: malformed("no name")),
                        avatar = GroupList.avatar(all.exact(T_AVATAR, GroupList.AVATAR_SIZE)),
                        key = all.exact(T_KEY, GroupEpochKeys.KEY_SIZE).let { key ?: malformed("key") },
                        people = people(all[T_PEOPLE] ?: malformed("no people")) + more,
                        signature = all.exact(T_SIGNATURE, Ed25519.SIGNATURE_SIZE),
                        joined = all[T_JOINED]?.let(::indices).orEmpty(),
                    )
                }
                KEY_UPDATE -> {
                    val all = read(fields, updateLimits)
                    val removed = all[T_REMOVED]?.map { it.toInt() and 0xFF }.orEmpty()
                    if (removed.toSet().size != removed.size) malformed("removed twice")
                    KeyUpdate(
                        eventId = MessageId.of(all.exact(T_EVENT, 16)),
                        groupId = all.exact(T_GROUP, 16),
                        revision = all.exact(T_NUMBERS, 8).u32At(0),
                        epoch = all.exact(T_NUMBERS, 8).u32At(4),
                        keyCheck = all.exact(T_KEY_CHECK, GroupEpochKeys.KEY_CHECK_SIZE),
                        listHash = all.exact(T_LIST_HASH, Sha256.SIZE),
                        signature = all.exact(T_UPDATE_SIGNATURE, Ed25519.SIGNATURE_SIZE),
                        base = all.optional(T_BASE, 4)?.u32At(0),
                        key = all.optional(T_NEW_KEY, GroupEpochKeys.KEY_SIZE)?.let { key ?: malformed("key") },
                        name = all[T_NEW_NAME]?.let(::name),
                        avatar = all.optional(T_NEW_AVATAR, GroupList.AVATAR_SIZE)?.let(GroupList::avatar),
                        added = all[T_ADDED]?.let(::people).orEmpty(),
                        removed = removed.toSet(),
                        joined = all[T_UPDATE_JOINED]?.let(::indices).orEmpty(),
                    )
                }
                INVENTORY -> {
                    val all = read(fields, inventoryLimits)
                    Inventory(
                        all.exact(T_SYNC_GROUP, 16),
                        answer = all.exact(T_FLAGS, 1)[0].toInt() and 1 == 1,
                        epochs =
                            part(all[T_EPOCHS] ?: malformed("no epochs")) {
                                buildMap {
                                    while (!exhausted()) {
                                        val epoch = bytes(4, "epoch").u32At(0)
                                        val counters = decodeCounters(bytes(5 * u8("count"), "entries"))
                                        if (size == MAX_EPOCHS || put(epoch, counters) != null) malformed("epochs")
                                    }
                                }
                            },
                    )
                }
                DATA ->
                    Data(
                        part(read(fields, dataLimits)[T_PACKETS] ?: malformed("no packets")) {
                            buildList {
                                while (!exhausted()) add(
                                    bytes(
                                        u16("packet").also { if (it !in 1..MeshPacket.MAX_SIZE) malformed("packet") },
                                        "packet",
                                    ),
                                )
                            }
                        },
                    )
                ANSWER -> {
                    val all = read(fields, answerLimits)
                    val declined =
                        when (all.exact(T_ANSWER, 1)[0]) {
                            DECLINED -> true
                            WHOLE_LIST -> false
                            else -> malformed("answer")
                        }
                    Answer(
                        MessageId.of(all.exact(T_EVENT, 16)),
                        all.exact(T_GROUP, 16),
                        all.exact(T_NUMBERS, 4).u32At(0),
                        declined,
                    )
                }
                else -> malformed("group payload")
            }

        private fun read(bytes: ByteArray, limits: Map<Int, Int>): Map<Int, ByteArray> =
            unwrap(Tlv.decode(bytes, limits))

        private inline fun <T> part(bytes: ByteArray, read: kotlinx.io.Source.() -> T): T =
            unwrap(decodeTotal(bytes) { read() })

        private fun <T> unwrap(decoded: Decoded<T>): T =
            when (decoded) {
                is Decoded.Ok -> decoded.value
                is Decoded.Malformed -> malformed(decoded.reason)
            }

        private fun people(bytes: ByteArray): List<GroupPerson> = part(bytes) { people() }

        private fun name(bytes: ByteArray): String = runCatching {
            bytes.decodeToString(throwOnInvalidSequence = true)
        }
            .getOrElse { malformed("name") }

        private fun Map<Int, ByteArray>.exact(type: Int, size: Int): ByteArray =
            this[type]?.takeIf { it.size == size } ?: malformed("tlv $type")

        private fun Map<Int, ByteArray>.optional(type: Int, size: Int): ByteArray? =
            this[type]?.also { if (it.size != size) malformed("tlv $type") }

        /** Bit 0 of the first byte is index 0. */
        private fun bitmap(indices: Set<Int>): ByteArray {
            val bits = ByteArray((indices.maxOrNull() ?: 0) / 8 + 1)
            for (index in indices) bits[index / 8] = (bits[index / 8].toInt() or (1 shl (index % 8))).toByte()
            return bits
        }

        private fun indices(bits: ByteArray): Set<Int> =
            (0 until 8 * bits.size).filterTo(LinkedHashSet()) { bits[it / 8].toInt() shr (it % 8) and 1 == 1 }
    }
}
