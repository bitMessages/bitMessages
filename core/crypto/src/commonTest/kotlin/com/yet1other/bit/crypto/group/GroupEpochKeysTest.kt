package com.yet1other.bit.crypto.group

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.measureTime

/**
 * The answers come from another implementation: Python's hmac and hashlib, and the ChaCha20-Poly1305 of its
 * cryptography package (OpenSSL).
 */
class GroupEpochKeysTest {

    private fun bytes(from: Int, count: Int) = ByteArray(count) { (from + it).toByte() }

    private fun ByteArray.hex() = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private val creator = bytes(100, 32)
    private val member = bytes(200, 32)
    private val groupId = GroupIds.groupId(creator, bytes(0, 16))
    private val epoch = 7L
    private val keys = GroupEpochKeys.of(groupId, epoch, bytes(0, 32))
    private val first = keys.firstKey(GroupChain.Content, 3, member)
    private val sender = GroupSender(groupId, epoch, 3, member)

    @Test
    fun theKeysOfAnEpochAreTheKnownOnes() {
        assertEquals("f4debeed7000fa0c746148c53e00ea7d", groupId.hex())
        assertEquals("3e14096eccb6f90b44bdd03f29b1524f89ad5b7af10559a321fffe9853071015", keys.tagKey.hex())
        assertEquals("5a3fb26e3d04a762863abcd43d268ff939980977f85996644966541a6a627277", keys.headKey.hex())
        assertEquals("30c80eedec25e94e", keys.keyCheck.hex())
        assertEquals("64306f222e3617d659e9ce2f9f9129aa4ffd03af69da378273bc163814df9cec", first.encoded().hex())
        assertEquals(
            "9fed2bc9edc0b0b15d078902959a89f405d7e6b5cdb921a9c358253348018bdd",
            keys.firstKey(GroupChain.State, 3, member).encoded().hex(),
        )
        assertEquals("6ad4d6541eef43c7c3fb0c4937de9834b771263a5448a0e21352ee93e2f3ce80", first.at(5).encoded().hex())
        assertEquals(
            "004cea59255999cba78383cd5cae76cfe7ee8cea4e2ae4ec51803180cdcf1bd8",
            first.at(5).withMessageKey { it.copyOf() }.hex(),
        )
    }

    @Test
    fun aMessageIsTheKnownOneAndOpensInItsPlaceOnly() {
        val key = first.at(5)
        val sealed = sender.seal(GroupChain.Content, key, "hello group".encodeToByteArray())
        assertEquals("df06aab350321a11170631d16246010c51be602724f15f8862c890", sealed.hex())
        assertEquals("hello group", sender.open(GroupChain.Content, key, sealed)?.decodeToString())

        assertNull(sender.open(GroupChain.State, key, sealed), "another chain")
        assertNull(sender.open(GroupChain.Content, first.at(6), sealed), "another counter")
        assertNull(
            sender.open(GroupChain.Content, ChainKey(6, key.encoded()), sealed),
            "another counter with the same key",
        )
        assertNull(GroupSender(groupId, epoch, 4, member).open(GroupChain.Content, key, sealed), "another index")
        assertNull(GroupSender(groupId, epoch, 3, creator).open(GroupChain.Content, key, sealed), "another person")
        assertNull(GroupSender(groupId, 8, 3, member).open(GroupChain.Content, key, sealed), "another epoch")
        assertNull(GroupSender(bytes(1, 16), epoch, 3, member).open(GroupChain.Content, key, sealed), "another group")
        for (i in sealed.indices) assertNull(
            sender.open(GroupChain.Content, key, sealed.copyOf().also { it[i] = (it[i] + 1).toByte() }),
        )
        for (size in 0 until sealed.size) assertNull(sender.open(GroupChain.Content, key, sealed.copyOf(size)))
    }

    /** Zeros must never encrypt, nor give the next key. */
    @Test
    fun aDestroyedKeyThrowsAndTakesNoOtherWithIt() {
        // A counter of its own: BouncyCastle refuses to seal with one key and nonce again.
        val key = first.at(11)
        val same = key.at(11)
        val next = key.at(12)
        val sealed = sender.seal(GroupChain.Content, same, byteArrayOf(1))
        key.destroy()
        assertFailsWith<IllegalStateException> { sender.seal(GroupChain.Content, key, byteArrayOf(1)) }
        assertFailsWith<IllegalStateException> { sender.open(GroupChain.Content, key, sealed) }
        assertFailsWith<IllegalStateException> { key.at(11) }
        assertFailsWith<IllegalStateException> { key.at(12) }
        assertFailsWith<IllegalStateException> { key.encoded() }
        assertContentEquals(byteArrayOf(1), sender.open(GroupChain.Content, same, sealed))
        assertContentEquals(first.at(12).encoded(), next.encoded())

        val taken = bytes(1, 32)
        ChainKey(1, taken).destroy()
        assertContentEquals(ByteArray(32), taken)
    }

    @Test
    fun theKeyOfAMessageIsZeroedAfterItsUseAlsoWhenThatFails() {
        lateinit var used: ByteArray
        first.withMessageKey { used = it }
        assertContentEquals(ByteArray(32), used)
        assertFailsWith<IllegalArgumentException> {
            first.withMessageKey {
                used = it
                require(false)
            }
        }
        assertContentEquals(ByteArray(32), used)
    }

    @Test
    fun aDestroyedEpochGivesNoChainAndKeepsWhatItGave() {
        val gone = GroupEpochKeys.of(groupId, epoch, bytes(0, 32))
        val chain = gone.firstKey(GroupChain.Content, 3, member)
        gone.destroy()
        assertFailsWith<IllegalStateException> { gone.firstKey(GroupChain.Content, 3, member) }
        assertContentEquals(first.encoded(), chain.encoded())
        assertContentEquals(keys.tagKey, gone.tagKey)
        assertContentEquals(keys.headKey, gone.headKey)
    }

    @Test
    fun theOuterPartAndTheIdAreTheKnownOnes() {
        val time = 1_800_000_000_123
        assertEquals("30976aa85fe106c9", GroupOuter.tag(keys.tagKey, time).hex())
        val head = byteArrayOf(0, 0, 0, 0, 5) + ByteArray(7) { -1 }
        val masked = GroupOuter.mask(keys.headKey, member.copyOf(8), time, bytes(50, 8), head)
        assertEquals("c0658f18baa3254f21fbe5f6", masked.hex())
        assertContentEquals(head, GroupOuter.mask(keys.headKey, member.copyOf(8), time, bytes(50, 8), masked))
        assertEquals("d3c97d24c39f8d231fdaf1b97c119fcb", sender.messageId(5).hex())
    }

    @Test
    fun aTagIsOfOneDay() {
        val day = 86_400_000L
        val noon = 20_000 * day + day / 2
        assertContentEquals(GroupOuter.tag(keys.tagKey, 20_000 * day), GroupOuter.tag(keys.tagKey, noon))
        assertFalse(GroupOuter.tag(keys.tagKey, noon).contentEquals(GroupOuter.tag(keys.tagKey, 20_000 * day - 1)))
        assertFalse(GroupOuter.tag(keys.tagKey, noon).contentEquals(GroupOuter.tag(keys.tagKey, 20_001 * day)))
    }

    @Test
    fun everyMemberEpochAndGroupHasOtherKeys() {
        val all = buildList {
            for (index in 0..2) for (chain in GroupChain.entries) add(
                keys.firstKey(chain, index, member).encoded().hex(),
            )
            add(keys.firstKey(GroupChain.Content, 0, creator).encoded().hex())
            add(GroupEpochKeys.of(groupId, 8, bytes(0, 32)).firstKey(GroupChain.Content, 0, member).encoded().hex())
            add(
                GroupEpochKeys.of(bytes(1, 16), 7, bytes(0, 32))
                    .firstKey(GroupChain.Content, 0, member)
                    .encoded()
                    .hex(),
            )
            add(GroupEpochKeys.of(groupId, 7, bytes(1, 32)).firstKey(GroupChain.Content, 0, member).encoded().hex())
        }
        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun aChainGoesForwardOnly() {
        assertContentEquals(first.at(9).encoded(), first.at(4).at(9).encoded())
        assertFailsWith<IllegalArgumentException> { first.at(4).at(3) }
        assertFailsWith<IllegalArgumentException> { ChainKey(0, ByteArray(32)) }
        assertFailsWith<IllegalArgumentException> { ChainKey(ChainKey.MAX_COUNTER + 1, ByteArray(32)) }
    }

    @Test
    fun nothingPrintsAKey() {
        val shown = "$keys $first $sender"
        assertEquals("GroupEpochKeys(***) ChainKey(***) GroupSender(***)", shown)
    }

    /**
     * The far jump of somebody who was away for long (§3): once an hour for an author at the most, so its time only has
     * to be bearable.
     */
    @Test
    fun sixtyFiveThousandStepsAreTheKnownOnesAndTakeATimeThatIsBearable() {
        var end = first
        val took = measureTime { end = first.at(65_536) }
        assertEquals("7394d7a5f124bfd752f9786eb943455939c56c51ca5d2a9774f8ca3c148295f4", end.encoded().hex())
        println("65 536 steps of a chain: $took")
        assertTrue(took.inWholeSeconds < 20, "$took")
    }
}
