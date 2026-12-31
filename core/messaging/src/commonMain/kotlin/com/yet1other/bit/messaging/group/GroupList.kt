package com.yet1other.bit.messaging.group

import com.yet1other.bit.common.bytes.bytes
import com.yet1other.bit.common.bytes.malformed
import com.yet1other.bit.common.bytes.u8
import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.crypto.Fingerprint
import com.yet1other.bit.crypto.KeyPair
import com.yet1other.bit.crypto.Sha256
import com.yet1other.bit.crypto.group.GroupEpochKeys
import com.yet1other.bit.database.group.model.GroupPerson
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.domain.identity.Nickname
import kotlinx.io.Buffer
import kotlinx.io.Source
import kotlinx.io.readByteArray

/**
 * The list of a group that its creator signs (docs/architecture/05-group-packets.md §4). [people]: by index, the
 * creator is 0. [avatar]: 3 bytes, never looked into here.
 */
internal class GroupList(
    val name: String,
    val avatar: Int,
    val revision: Long,
    val epoch: Long,
    val people: List<GroupPerson>,
) {
    val hash: ByteArray by lazy {
        val name = name.encodeToByteArray()
        Sha256.hash(
            byteArrayOf(name.size.toByte()) + name + avatarBytes(avatar) + people.size.toByte() + encode(people),
        )
    }

    /** What nobody may send, also the creator: a phone takes no such list. */
    val isSound: Boolean
        get() =
            GroupLimits.normalizeName(name) == name &&
                revision in 1..MAX_NUMBER &&
                epoch in 1..revision &&
                people.size in 1..GroupLimits.MAX_LIST &&
                people.first().index == 0 &&
                people.zipWithNext().all { (a, b) -> a.index < b.index } &&
                people.all { it.since in 1..revision } &&
                people.map { Fingerprint.peerId(it.fingerprint) }.toSet().size == people.size

    fun sign(signingKey: ByteArray, groupId: ByteArray, keyCheck: ByteArray): ByteArray =
        Ed25519.sign(signingKey, signed(groupId, revision, epoch, keyCheck, hash))

    companion object {
        const val MAX_NUMBER = 0x7FFF_FFFFL

        fun isSigned(
            creator: ByteArray,
            groupId: ByteArray,
            revision: Long,
            epoch: Long,
            keyCheck: ByteArray,
            hash: ByteArray,
            signature: ByteArray,
        ): Boolean = Ed25519.verify(creator, signed(groupId, revision, epoch, keyCheck, hash), signature)

        private fun signed(
            groupId: ByteArray,
            revision: Long,
            epoch: Long,
            keyCheck: ByteArray,
            hash: ByteArray,
        ): ByteArray {
            require(
                groupId.size == GroupEpochKeys.GROUP_ID_SIZE &&
                    keyCheck.size == GroupEpochKeys.KEY_CHECK_SIZE &&
                    hash.size == Sha256.SIZE,
            )
            return "bitmessage/group-list/1".encodeToByteArray() +
                groupId +
                u32(revision) +
                u32(epoch) +
                keyCheck +
                hash
        }

        const val AVATAR_SIZE = 3

        fun avatarBytes(avatar: Int): ByteArray = u32(avatar.toLong()).copyOfRange(1, 4)

        fun avatar(bytes: ByteArray): Int = bytes.fold(0) { all, byte -> (all shl 8) or (byte.toInt() and 0xFF) }

        /** The biggest entry. */
        const val MAX_ENTRY = 1 + 4 + 2 * KeyPair.KEY_SIZE + 1 + Nickname.MAX_BYTES

        fun encode(people: List<GroupPerson>): ByteArray {
            val out = Buffer()
            for (person in people) {
                val nickname = person.nickname.encodeToByteArray()
                out.writeByte(person.index.toByte())
                out.write(u32(person.since))
                out.write(person.noiseKey)
                out.write(person.signingKey)
                out.writeByte(nickname.size.toByte())
                out.write(nickname)
            }
            return out.readByteArray()
        }

        /** Reads entries to the end. */
        fun Source.people(): List<GroupPerson> = buildList {
            while (!exhausted()) {
                val index = u8("index")
                if (index > GroupEpochKeys.MAX_INDEX || size >= GroupLimits.MAX_LIST) malformed("index")
                val since = bytes(4, "since").u32At(0)
                val noiseKey = bytes(KeyPair.KEY_SIZE, "noise key")
                val signingKey = bytes(KeyPair.KEY_SIZE, "signing key")
                val nickname =
                    bytes(u8("nickname").also { if (it !in 1..Nickname.MAX_BYTES) malformed("nickname") }, "nickname")
                val text = runCatching {
                    nickname.decodeToString(throwOnInvalidSequence = true)
                }
                    .getOrElse { malformed("nickname") }
                add(GroupPerson(index, since, Fingerprint.of(noiseKey, signingKey), noiseKey, signingKey, text))
            }
        }
    }
}
