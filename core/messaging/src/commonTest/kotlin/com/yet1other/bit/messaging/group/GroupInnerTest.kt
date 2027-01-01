package com.yet1other.bit.messaging.group

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.crypto.group.GroupChain
import com.yet1other.bit.mesh.wire.GroupMessage
import com.yet1other.bit.messaging.group.model.GroupHead
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GroupInnerTest {

    private inline fun <reified T : GroupInner> read(bytes: ByteArray): T =
        assertIs<T>((GroupInner.decode(bytes) as Decoded.Ok).value)

    private fun isMalformed(hex: String) = assertIs<Decoded.Malformed>(GroupInner.decode(hex.hexToBytes()), hex)

    @Test
    fun aShortTextHasTheBytesOfTheDraft() {
        val bytes = GroupInner.text("hi", 1, null, skipped = 0).single()
        assertEquals("01" + "81080000000000000001" + "82026869", bytes.toHex())
        val text = read<GroupInner.Text>(bytes)
        assertEquals(listOf(0, 1, 0), listOf(text.index, text.count, text.skipped))
        assertEquals(1L, text.sentAtMs)
        assertNull(text.replyTo)
        assertEquals("83" + "8100", GroupInner.encode(GroupInner.Have(emptyMap())).toHex())
        assertEquals(
            emptyMap(),
            ((GroupInner.decode("838100".hexToBytes()) as Decoded.Ok).value as GroupInner.Have).counters,
        )
        assertEquals(
            "83" + "810a" + "0000000005" + "02ffffffff",
            GroupInner.encode(GroupInner.Have(linkedMapOf(0 to 5L, 2 to 0xFFFF_FFFFL))).toHex(),
        )
        assertEquals(
            "81" + "81080000000000000007" + "06020010",
            GroupInner.encode(GroupInner.Joined(7, skipped = 16)).toHex(),
        )
    }

    /** ADR-061: up to 6 packets; the longest text needs 5, also with everything a first part can have. */
    @Test
    fun theLongestTextFitsAndComesBackCutBetweenBytes() {
        val whole = "я".repeat(2_048)
        val reply = ByteArray(16) { 9 }
        val packets = GroupInner.text(whole, 5, reply, skipped = GroupInner.MAX_SKIPPED)
        assertEquals(5, packets.size)
        packets.forEach {
            assertTrue(it.size <= GroupInner.ROOM)
            assertTrue(GroupPadding.pad(it).size + 16 in GroupMessage.CIPHERTEXTS)
        }
        val parts = packets.map { read<GroupInner.Text>(it) }
        assertEquals(whole, parts.map { it.body }.reduce(ByteArray::plus).decodeToString())
        assertEquals((0..4).map { it to 5 }, parts.map { it.index to it.count })
        assertContentEquals(reply, parts[0].replyTo)
        assertEquals(listOf(GroupInner.MAX_SKIPPED, 0, 0, 0, 0), parts.map { it.skipped })
        assertTrue(parts.drop(1).all { it.sentAtMs == null && it.replyTo == null })
    }

    @Test
    fun aLaterKindIsSkippedOrShownByItsNumber() {
        val content = read<GroupInner.Unknown>("02" + "9903010203" + "06020003")
        assertTrue(content.shown)
        assertEquals(3, content.skipped)
        assertTrue(!read<GroupInner.Unknown>("90").shown)
        assertEquals(0, read<GroupInner.Unknown>("90ffffffff").skipped)
    }

    @Test
    fun aCallSaysWhoIsInItAndNobodyWhenItIsOver() {
        val hex = "84" + "81080000000000000007" + "82040000003d" + "83020005"
        assertEquals(hex, GroupInner.encode(GroupInner.Call(7, seconds = 61, people = listOf(0, 5))).toHex())
        val call = read<GroupInner.Call>(hex)
        assertEquals(listOf(7L, 61L), listOf(call.id, call.seconds))
        assertEquals(listOf(0, 5), call.people)
        assertEquals(emptyList(), read<GroupInner.Call>("84" + "81080000000000000007" + "82040000003d" + "8300").people)
        isMalformed("84" + "81080000000000000007" + "82040000003d") // nobody is named, not even nobody
        isMalformed("84" + "81080000000000000007" + "82040000003d" + "83020505")
        isMalformed("84" + "81080000000000000007" + "82040000003d" + "830700010203040506") // seven
    }

    private inline fun <reified T : GroupInner> read(hex: String): T = read(hex.hexToBytes())

    @Test
    fun whatIsNotOneIsMalformed() {
        val at = "81080000000000000001"
        isMalformed("")
        isMalformed("01$at") // no text
        isMalformed("01${at}8200") // an empty one
        isMalformed("0182026869") // no time in the first part
        isMalformed("01${at}8202686904020102") // a time in the second part
        isMalformed("01820268690402" + "0202") // part 2 of 2
        isMalformed("01${at}820268690402" + "0001") // one part
        isMalformed("01${at}820268690402" + "0007") // too many
        isMalformed("01820268690402" + "0102" + "0310" + "00".repeat(16)) // a reply in the second part
        isMalformed("01${at}8202686906020000")
        isMalformed("01${at}82026869" + "06020411") // 1 041
        isMalformed("01${at}82026869${at}")
        isMalformed("81")
        isMalformed("8181070000000000000001")
        isMalformed("83")
        isMalformed("83810400000000")
        isMalformed("83810a" + "0000000005" + "0000000006") // an author twice
    }

    @Test
    fun theHeadNamesUpToSevenWhoLackIt() {
        val head = GroupHead(GroupChain.State, 0x01020304, listOf(0, 254))
        assertEquals("01" + "01020304" + "00fe" + "ffffffffff", head.encode().toHex())
        val read = GroupHead.decode(head.encode())!!
        assertEquals(
            Triple(GroupChain.State, 0x01020304L, listOf(0, 254)),
            Triple(read.chain, read.counter, read.lacks),
        )
        assertNull(GroupHead.decode(("02" + "00000001" + "ff".repeat(7)).hexToBytes()), "a chain of a later version")
        assertNull(GroupHead.decode(("00" + "00000000" + "ff".repeat(7)).hexToBytes()), "counters start at 1")
    }

    @Test
    fun thePaddingHasThreeSizesAndABrokenLengthIsNoText() {
        assertEquals(
            listOf(126, 126, 382, 382, 894, 894),
            listOf(0, 124, 125, 380, 381, 892).map { GroupPadding.pad(ByteArray(it)).size },
        )
        val inner = ByteArray(124) { it.toByte() }
        assertContentEquals(inner, GroupPadding.unpad(GroupPadding.pad(inner)))
        assertNull(GroupPadding.unpad(byteArrayOf(0, 3, 1, 1)))
        assertNull(GroupPadding.unpad(byteArrayOf(0)))
    }
}
