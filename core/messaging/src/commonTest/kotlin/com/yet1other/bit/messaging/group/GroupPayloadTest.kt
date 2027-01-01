package com.yet1other.bit.messaging.group

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.crypto.Ed25519
import com.yet1other.bit.crypto.Fingerprint
import com.yet1other.bit.crypto.KeyPair
import com.yet1other.bit.database.group.model.GroupPerson
import com.yet1other.bit.mesh.wire.Tlv
import com.yet1other.bit.messaging.inner.GroupPayload
import com.yet1other.bit.messaging.inner.InnerPayload
import com.yet1other.bit.messaging.inner.KeyInPayload
import com.yet1other.bit.messaging.model.MessageId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class GroupPayloadTest {

    private val event = MessageId.of(ByteArray(16) { 1 })
    private val group = ByteArray(16) { 2 }
    private val signature = ByteArray(64) { 3 }

    private fun person(index: Int, since: Long = 1, key: Int = index, name: String = "P$index"): GroupPerson {
        val noise = ByteArray(32) { (key + 1).toByte() }
        val signing = ByteArray(32) { (key / 200 + 7).toByte() }
        return GroupPerson(index, since, Fingerprint.of(noise, signing), noise, signing, name)
    }

    private inline fun <reified T : GroupPayload> back(payload: T): T =
        assertIs<T>((InnerPayload.decode(InnerPayload.encode(payload)) as Decoded.Ok).value)

    private fun same(a: List<GroupPerson>, b: List<GroupPerson>) =
        assertEquals(GroupList.encode(a).toHex(), GroupList.encode(b).toHex())

    @Test
    fun anInvitationKeepsAll255() {
        val people = (0..254).map { person(it, name = "я".repeat(16)) }
        val read =
            back(
                GroupPayload.Invite(
                    event,
                    ByteArray(16) { 4 },
                    9,
                    7,
                    "Camp",
                    0x10_2030,
                    ByteArray(32) { 5 },
                    people,
                    signature,
                    setOf(0, 254),
                ),
            )
        same(people, read.people)
        assertContentEquals(people[254].fingerprint, read.people[254].fingerprint, "computed from the keys")
        assertEquals(
            listOf<Any>(event, 9L, 7L, "Camp", 0x10_2030, setOf(0, 254)),
            listOf(read.eventId, read.revision, read.epoch, read.name, read.avatar, read.joined),
        )
        assertTrue(GroupList("Camp", 7, 9, 7, people).isSound)
    }

    /** The decoder gets zeros in place of the key, and a broken payload is zeroed as well as a good one. */
    @Test
    fun theKeyOfAnEpochGoesPastTheBuffers() {
        val key = ByteArray(32) { (it + 100).toByte() }
        val people = List(9) { person(it) }
        val invite =
            InnerPayload.encode(
                GroupPayload.Invite(event, ByteArray(16) { 4 }, 9, 7, "Camp", 0, key, people, signature, setOf(0)),
            )
        val update =
            InnerPayload.encode(
                GroupPayload.KeyUpdate(
                    event,
                    group,
                    9,
                    7,
                    ByteArray(8),
                    ByteArray(32),
                    signature,
                    base = 8,
                    key = key,
                    added = people,
                ),
            )
        for (bytes in listOf(invite, update)) {
            assertEquals(1, key.toHex().toRegex().findAll(bytes.toHex()).count())
            val before = bytes.copyOf()
            val (rest, found) = KeyInPayload.apart(bytes)
            assertContentEquals(key, found)
            assertEquals(bytes.toHex().replace(key.toHex(), "00".repeat(32)), rest.toHex())
            assertContentEquals(before, bytes, "a decoder changes nothing")
            for (size in listOf(1, 40, bytes.size)) assertTrue(
                bytes.copyOf(size).also(GroupPayload::forget).all { it == 0.toByte() },
                "$size B",
            )
            for (size in 0..bytes.size) KeyInPayload.apart(bytes.copyOf(size))
        }
        assertContentEquals(
            key,
            back(GroupPayload.Invite(event, ByteArray(16), 1, 1, "Camp", 0, key, people, signature, setOf(0))).key,
        )
        assertContentEquals(
            key,
            back(
                    GroupPayload.KeyUpdate(
                        event,
                        group,
                        9,
                        7,
                        ByteArray(8),
                        ByteArray(32),
                        signature,
                        base = 8,
                        key = key,
                    ),
                )
                .key,
        )
        val answer = InnerPayload.encode(GroupPayload.Answer(event, group, 1, declined = true))
        assertContentEquals(answer, answer.copyOf().also(GroupPayload::forget), "only what can have a key")
    }

    @Test
    fun anUpdateHasThreeUses() {
        val change =
            back(
                GroupPayload.KeyUpdate(
                    event,
                    group,
                    9,
                    7,
                    ByteArray(8),
                    ByteArray(32),
                    signature,
                    base = 8,
                    key = ByteArray(32),
                    added = listOf(person(3)),
                    removed = setOf(200, 1),
                    joined = setOf(9),
                ),
            )
        same(listOf(person(3)), change.added)
        assertEquals(
            listOf(8L, null, setOf(200, 1), setOf(9)),
            listOf(change.base, change.name, change.removed, change.joined),
        )
        val rename =
            back(
                GroupPayload.KeyUpdate(
                    event,
                    group,
                    9,
                    7,
                    ByteArray(8),
                    ByteArray(32),
                    signature,
                    base = 8,
                    name = "Hike",
                ),
            )
        assertEquals("Hike" to null, rename.name to rename.avatar)
        val redrawn =
            back(
                GroupPayload.KeyUpdate(
                    event,
                    group,
                    9,
                    7,
                    ByteArray(8),
                    ByteArray(32),
                    signature,
                    base = 8,
                    avatar = 0xFE_0001,
                ),
            )
        assertEquals(null to 0xFE_0001, redrawn.name to redrawn.avatar)
        val out = back(GroupPayload.KeyUpdate(event, group, 9, 7, ByteArray(8), ByteArray(32), signature))
        assertEquals(listOf(null, null), listOf(out.base, out.key))
    }

    @Test
    fun theSyncAndTheAnswerComeBack() {
        val inventory =
            back(GroupPayload.Inventory(group, answer = true, mapOf(3L to mapOf(0 to 5L, 254 to 1L), 2L to emptyMap())))
        assertTrue(inventory.answer)
        assertEquals(mapOf(3L to mapOf(0 to 5L, 254 to 1L), 2L to emptyMap()), inventory.epochs)
        val data = back(GroupPayload.Data(listOf(ByteArray(256) { 1 }, ByteArray(1_024) { 2 })))
        assertEquals(listOf(256, 1_024), data.packets.map { it.size })
        assertTrue(back(GroupPayload.Answer(event, group, 5, declined = true)).declined)
        assertFalse(back(GroupPayload.Answer(event, group, 5, declined = false)).declined)
    }

    @Test
    fun garbageIsMalformedAndCutsAreToo() {
        val all =
            listOf(
                GroupPayload.Invite(
                    event,
                    ByteArray(16),
                    1,
                    1,
                    "Camp",
                    0xFF_FFFF,
                    ByteArray(32),
                    listOf(person(0), person(1)),
                    signature,
                    setOf(0),
                ),
                GroupPayload.KeyUpdate(
                    event,
                    group,
                    2,
                    2,
                    ByteArray(8),
                    ByteArray(32),
                    signature,
                    base = 1,
                    added = listOf(person(1)),
                    removed = setOf(2),
                ),
                GroupPayload.Inventory(group, false, mapOf(1L to mapOf(1 to 1L))),
                GroupPayload.Answer(event, group, 1, declined = true),
            )
        for (payload in all) {
            val bytes = InnerPayload.encode(payload)
            val required =
                bytes.size -
                    if (payload is GroupPayload.Invite) 0 else if (payload is GroupPayload.KeyUpdate) 200 else 0
            for (size in 1 until required) assertIs<Decoded.Malformed>(
                InnerPayload.decode(bytes.copyOf(size)),
                "$size of ${bytes.size}",
            )
        }
        fun code(code: Int, vararg fields: Pair<Int, ByteArray>) =
            InnerPayload.decode(
                byteArrayOf(code.toByte()) +
                    fields.fold(Tlv.Writer()) { tlv, (type, value) -> tlv.put(type, value) }.toByteArray(),
            )
        // Nine epochs; an epoch twice; a count beyond the bytes.
        assertIs<Decoded.Malformed>(
            code(
                0x32,
                0x81 to group,
                0x82 to ByteArray(1),
                0x83 to (1L..9L).map { u32(it) + 0 }.reduce(ByteArray::plus),
            ),
        )
        assertIs<Decoded.Malformed>(code(0x32, 0x81 to group, 0x82 to ByteArray(1), 0x83 to u32(1) + 0 + u32(1) + 0))
        assertIs<Decoded.Malformed>(
            code(0x32, 0x81 to group, 0x82 to ByteArray(1), 0x83 to u32(1) + 200.toByte() + ByteArray(5)),
        )
        assertIs<Decoded.Malformed>(code(0x33, 0x81 to byteArrayOf(0, 0)), "an empty packet")
        assertIs<Decoded.Malformed>(code(0x33, 0x81 to byteArrayOf(4, 1) + ByteArray(1_025)))
        assertIs<Decoded.Malformed>(code(0x33, 0x81 to ByteArray(GroupPayload.MAX_DATA_BYTES + 1)))
        assertIs<Decoded.Malformed>(
            code(0x34, 0x81 to event.toBytes(), 0x82 to group, 0x83 to u32(1), 0x84 to byteArrayOf(3)),
            "a later answer",
        )
    }

    @Test
    fun theAvatarIsThreeBytesAndAnInvitationHasOne() {
        fun fields(avatar: ByteArray?, code: Int): ByteArray {
            val tlv = Tlv.Writer().put(0x81, event.toBytes()).put(0x82, group).put(0x83, u32(1) + u32(1))
            if (code == 0x30)
                tlv.put(0x84, "Camp".encodeToByteArray())
                    .put(0x85, ByteArray(32))
                    .put(0x86, GroupList.encode(listOf(person(0))))
                    .put(0x88, signature)
            else tlv.put(0x84, ByteArray(8)).put(0x85, ByteArray(32)).put(0x86, signature)
            if (avatar != null) tlv.put(if (code == 0x30) 0x8A else 0x0D, avatar)
            return byteArrayOf(code.toByte()) + tlv.toByteArray()
        }
        fun read(avatar: ByteArray?, code: Int) = InnerPayload.decode(fields(avatar, code))
        assertIs<Decoded.Ok<InnerPayload>>(read(byteArrayOf(1, 2, 3), 0x30))
        assertIs<Decoded.Malformed>(read(null, 0x30))
        assertIs<Decoded.Ok<InnerPayload>>(read(null, 0x31))
        for (size in listOf(0, 2, 4)) for (code in listOf(0x30, 0x31)) assertIs<Decoded.Malformed>(
            read(ByteArray(size), code),
            "$size B in $code",
        )
    }

    @Test
    fun aListThatNobodyMaySendIsNotSound() {
        val good = listOf(person(0), person(1), person(2))
        fun sound(people: List<GroupPerson>, revision: Long = 3, epoch: Long = 2, name: String = "Camp") =
            GroupList(name, 7, revision, epoch, people).isSound
        assertTrue(sound(good))
        assertFalse(sound(emptyList()))
        assertFalse(sound(good.drop(1)), "no creator")
        assertFalse(sound(good.reversed()))
        assertFalse(sound(good + person(2, key = 9)), "an index twice")
        assertFalse(sound(good + person(3, key = 1)), "a person twice")
        assertFalse(sound(good + person(3, since = 4)), "from a later list")
        assertFalse(sound(good + person(3, since = 0)))
        assertFalse(sound(good, epoch = 4))
        assertFalse(sound(good, epoch = 0))
        assertFalse(sound(good, name = " Camp"))
        assertFalse(sound(good, name = "a\nb"))
        assertFalse(sound(good, name = "a\u202Eb"), "turns what stands around it")
        assertFalse(sound(good, name = "\u200B"), "nothing to see")
    }

    @Test
    fun theSignatureCoversEveryPart() {
        val creator = Ed25519.keyPair(ByteArray(KeyPair.KEY_SIZE) { 7 })
        val list = GroupList("Camp", 7, 3, 2, listOf(person(0), person(1)))
        val check = ByteArray(8) { 8 }
        val signed = list.sign(creator.privateKey, group, check)
        fun ok(
            key: ByteArray = creator.publicKey,
            id: ByteArray = group,
            revision: Long = 3,
            epoch: Long = 2,
            keyCheck: ByteArray = check,
            hash: ByteArray = list.hash,
        ) = GroupList.isSigned(key, id, revision, epoch, keyCheck, hash, signed)
        assertTrue(ok())
        assertFalse(ok(key = Ed25519.keyPair(ByteArray(32) { 6 }).publicKey))
        assertFalse(ok(id = ByteArray(16)))
        assertFalse(ok(revision = 4))
        assertFalse(ok(epoch = 3))
        assertFalse(ok(keyCheck = ByteArray(8)))
        val others =
            listOf(
                GroupList("Cam", 7, 3, 2, list.people),
                GroupList("Camp", 8, 3, 2, list.people),
                GroupList("Camp", 0xFF_FFFF, 3, 2, list.people),
                GroupList("Camp", 7, 3, 2, list.people.take(1)),
                GroupList("Camp", 7, 3, 2, listOf(person(0), person(1, since = 2))),
                GroupList("Camp", 7, 3, 2, listOf(person(0), person(1, name = "Q"))),
                GroupList("Camp", 7, 3, 2, listOf(person(0), person(2, key = 1, name = "P1"))),
            )
        for (other in others) assertFalse(ok(hash = other.hash))
    }
}
