package com.yet1other.bit.vault

import com.yet1other.bit.crypto.group.ChainKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GroupKeyStoreTest {

    /** [refuse]: the number of the write that fails, and every one after it. */
    private class Entries : SecretStore {
        val map = LinkedHashMap<String, String>()
        var refuse = Int.MAX_VALUE
        var writes = 0
        var before: suspend (Int) -> Unit = {}
        private suspend fun write(change: () -> Unit) {
            before(writes + 1)
            check(++writes < refuse) { "refused" }
            change()
        }
        var trouble: Exception? = null

        /** Entries that the key store has and cannot open. */
        val damaged = HashMap<String, Exception>()
        override suspend fun get(key: String) = (trouble ?: damaged[key])?.let { throw it } ?: map[key]?.ifEmpty { null }
        override suspend fun put(key: String, value: String) = write {
            map[key] = value
            damaged.remove(key)
        }
        override suspend fun delete(key: String) = write { map.remove(key) }
    }

    private val entries = Entries().apply { map[DefaultKeyVault.IDENTITY_KEY] = "ab" }
    private val store = DefaultGroupKeyStore(entries)
    private val hike = GroupEpochId(ByteArray(16) { 1 }, 1)

    private fun chains(seed: Int, content: Long = 1, state: Long = 1) =
        MemberChains(ChainKey(content, ByteArray(32) { seed.toByte() }), ChainKey(state, ByteArray(32) { (seed + 1).toByte() }))

    private fun keys(epochKey: ByteArray? = null, others: Map<Int, MemberChains> = mapOf(0 to chains(10), 254 to chains(20, content = ChainKey.MAX_COUNTER, state = 7))) =
        StoredGroupKeys(ByteArray(32) { 3 }, ByteArray(32) { 4 }, OwnChains(chains(30, 17, 33), epochKey), others)

    @Test
    fun whatIsWrittenIsRead() = runTest {
        store.create(hike, keys(epochKey = ByteArray(32) { 5 }))
        val read = assertNotNull(DefaultGroupKeyStore(entries).read(hike))
        assertContentEquals(ByteArray(32) { 3 }, read.tagKey)
        assertContentEquals(ByteArray(32) { 4 }, read.headKey)
        assertContentEquals(ByteArray(32) { 5 }, read.own.epochKey)
        assertEquals(17L to 33L, read.own.chains.content.counter to read.own.chains.state.counter)
        assertEquals(setOf(0, 254), read.others.keys)
        val last = read.others.getValue(254)
        assertEquals(ChainKey.MAX_COUNTER to 7L, last.content.counter to last.state.counter)
        assertContentEquals(ByteArray(32) { 21 }, last.state.encoded())

        store.putOwn(hike, OwnChains(chains(30, 49, 33)))
        assertNull(store.read(hike)?.own?.epochKey, "everybody has it")
        store.putOthers(hike, keys(others = emptyMap()))
        assertEquals(49L to 0, store.read(hike)!!.let { it.own.chains.content.counter to it.others.size })
        assertNull(store.read(hike.copy(epoch = 2)))
    }

    @Test
    fun anEpochHasNoEntryLeftAfterItsDelete() = runTest {
        store.create(hike, keys())
        store.create(hike.copy(epoch = 2), keys())
        assertEquals(setOf(hike, hike.copy(epoch = 2)), store.epochs())
        store.delete(listOf(hike, GroupEpochId("ff", 9)))
        assertEquals(setOf(hike.copy(epoch = 2)), store.epochs())
        assertNull(store.read(hike))
        store.delete(store.epochs())
        assertEquals(mapOf(DefaultKeyVault.IDENTITY_KEY to "ab", "group.index" to ""), entries.map)
    }

    /** At every write: what is there is whole or not read, and the index names it. */
    @Test
    fun aCrashLeavesNoEntryWithoutAName() = runTest {
        for (refuse in 1..3) {
            entries.map.keys.removeAll { it != DefaultKeyVault.IDENTITY_KEY }
            entries.writes = 0
            entries.refuse = refuse
            assertFailsWith<IllegalStateException> { store.create(hike, keys()) }
            entries.refuse = Int.MAX_VALUE
            assertNull(store.read(hike))
            if (entries.map.size > 2) assertEquals(setOf(hike), store.epochs())
            store.delete(listOf(hike))
            assertTrue(entries.map.keys.all { it == "group.index" || it == DefaultKeyVault.IDENTITY_KEY })
        }
    }

    @Test
    fun aDamagedEntryIsNone() = runTest {
        store.create(hike, keys())
        val whole = LinkedHashMap(entries.map)
        for (name in whole.keys - "group.index" - DefaultKeyVault.IDENTITY_KEY) for (value in listOf("", "zz", "01", "02" + whole.getValue(name).drop(2), whole.getValue(name).dropLast(2))) {
            entries.map.putAll(whole)
            entries.map[name] = value
            assertNull(store.read(hike), "$name $value".take(60).length.toString())
        }
    }

    /** Each of the two entries alone. After a lock the entry is there, so that is no damage. */
    @Test
    fun anEntryThatDoesNotOpenIsNoneAndALockIsThrown() = runTest {
        store.create(hike, keys())
        val other = hike.copy(epoch = 2)
        store.create(other, keys())
        for (name in entries.map.keys.filter { it.startsWith("group.") && it != "group.index" && ".1" in it }) {
            entries.damaged[name] = IllegalStateException("the entry cannot be opened")
            assertNull(store.read(hike))
            assertNotNull(store.read(other))
            entries.damaged[name] = SecretsLockedException()
            assertFailsWith<SecretsLockedException> { store.read(hike) }
            entries.damaged[name] = CancellationException()
            assertFailsWith<CancellationException> { store.read(hike) }
            entries.damaged.clear()
        }
    }

    @Test
    fun aDamagedIndexIsWrittenAnewFromTheTablesAndTheWipeFindsAll() = runTest {
        newIdentity()
        val store = DefaultGroupKeyStore(entries)
        val other = hike.copy(epoch = 2)
        store.create(hike, keys())
        store.create(other, keys())
        entries.damaged["group.index"] = SecretsLockedException()
        assertFailsWith<SecretsLockedException> { store.keepOnly(setOf(hike)) }
        assertNotNull(store.read(other), "nothing is erased by a guess")
        entries.damaged["group.index"] = IllegalStateException("the entry cannot be opened")
        store.keepOnly(setOf(hike, other))
        assertEquals(setOf(hike, other), store.epochs())
        val writes = entries.writes
        store.keepOnly(setOf(hike, other))
        assertEquals(writes, entries.writes, "no write at each start")
        store.keepOnly(setOf(hike))
        assertNull(store.read(other))
        // One that opens and says less than the tables.
        entries.map["group.index"] = "nonsense"
        store.keepOnly(setOf(hike))
        entries.eraseKeys()
        assertEquals(emptySet(), entries.map.filterValues { it.isNotEmpty() }.keys)
    }

    @Test
    fun theWipeTakesTheIdentityAndEveryGroupAndLeavesTheRest() = runTest {
        newIdentity()
        entries.put("saved-keep", "x")
        store.create(hike, keys())
        store.create(hike.copy(epoch = 2), keys())
        entries.eraseKeys()
        assertEquals(setOf("saved-keep"), entries.map.filterValues { it.isNotEmpty() }.keys)
        assertEquals(KeyVaultResult.Absent, DefaultKeyVault(entries).identity())
        entries.eraseKeys()
    }

    @Test
    fun aWipeThatWasRefusedEndsWhenItIsDoneAgain() = runTest {
        for (refuse in 1..6) {
            entries.map.clear()
            entries.refuse = Int.MAX_VALUE
            newIdentity()
            val store = DefaultGroupKeyStore(entries)
            store.create(hike, keys())
            store.create(hike.copy(epoch = 2), keys())
            entries.writes = 0
            entries.refuse = refuse
            assertFailsWith<IllegalStateException> { entries.eraseKeys() }
            entries.refuse = Int.MAX_VALUE
            entries.eraseKeys()
            assertEquals(emptySet(), entries.map.filterValues { it.isNotEmpty() }.keys)
        }
    }

    @Test
    fun aDamagedIndexDoesNotHoldUpTheWipeAndALockDoes() = runTest {
        newIdentity()
        store.create(hike, keys())
        entries.trouble = SecretsLockedException()
        assertFailsWith<SecretsLockedException> { entries.eraseKeys() }
        assertEquals("group.index" in entries.map, true)
        entries.trouble = IllegalStateException("cannot be opened")
        entries.eraseKeys()
        assertTrue("group.index" !in entries.map)
    }

    private suspend fun newIdentity() {
        entries.map.remove(DefaultKeyVault.IDENTITY_KEY)
        assertTrue(DefaultKeyVault(entries).createIdentity() is KeyVaultResult.Present)
    }

    /** The wipe comes right before the nth write of what the engine was doing. */
    @Test
    fun aWriteThatWasOnItsWayLeavesNoKeyBehindTheWipe() = runTest {
        val works = listOf<suspend (GroupKeyStore) -> Unit>(
            { it.create(hike.copy(epoch = 2), keys()) },
            { it.putOwn(hike, OwnChains(chains(30, 49, 33))) },
            { it.putOthers(hike, keys()) },
            { it.delete(listOf(hike)) },
            { it.keepOnly(setOf(hike)) },
        )
        for (work in works) for (at in 1..3) {
            entries.map.clear()
            newIdentity()
            val store = DefaultGroupKeyStore(entries)
            store.create(hike, keys())
            store.create(hike.copy(epoch = 3), keys())
            entries.writes = 0
            var isWiped = false
            entries.before = { n ->
                if (n == at && !isWiped) {
                    isWiped = true
                    entries.eraseKeys()
                }
            }
            val ended = runCatching { work(store) }.exceptionOrNull()
            entries.before = {}
            if (!isWiped) continue
            assertTrue(ended is CancellationException, "$ended")
            assertEquals(emptySet(), entries.map.filterValues { it.isNotEmpty() }.keys)
            // The old engine is still there when the next person begins.
            newIdentity()
            val own = entries.map.toMap()
            for (again in works) assertFailsWith<CancellationException> { again(store) }
            assertEquals(own, entries.map)
        }
    }

    @Test
    fun nothingPrintsAKeyOrAGroup() = runTest {
        val shown = "$hike ${keys()} ${keys().own} ${chains(1)}"
        assertEquals("GroupEpochId(***) StoredGroupKeys(***) OwnChains(***) MemberChains(***)", shown)
    }
}
