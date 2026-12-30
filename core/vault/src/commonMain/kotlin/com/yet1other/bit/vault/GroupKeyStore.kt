package com.yet1other.bit.vault

import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.crypto.group.ChainKey
import com.yet1other.bit.crypto.group.GroupEpochKeys
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** An epoch of a group. Never printed: it names the group. */
data class GroupEpochId(val groupId: String, val epoch: Long) {
    constructor(groupId: ByteArray, epoch: Long) : this(groupId.toHex(), epoch)

    override fun toString(): String = "GroupEpochId(***)"
}

/** Where both chains of a member stand. */
class MemberChains(val content: ChainKey, val state: ChainKey) {
    fun destroy() {
        content.destroy()
        state.destroy()
    }

    override fun toString(): String = "MemberChains(***)"
}

/**
 * What this phone writes with. Written ahead: every counter below that of a chain here may have been used, so it is
 * where a chain goes on after a start. [epochKey]: on the creator's phone, until every member has it.
 */
class OwnChains(val chains: MemberChains, val epochKey: ByteArray? = null) {
    override fun toString(): String = "OwnChains(***)"
}

class StoredGroupKeys(
    val tagKey: ByteArray,
    val headKey: ByteArray,
    val own: OwnChains,
    val others: Map<Int, MemberChains>,
) {
    /** Zeroes them all: for keys that nobody took over. */
    fun destroy() {
        tagKey.fill(0)
        headKey.fill(0)
        own.chains.destroy()
        own.epochKey?.fill(0)
        others.values.forEach(MemberChains::destroy)
    }

    override fun toString(): String = "StoredGroupKeys(***)"
}

/**
 * The keys of groups (ADR-061), two entries for each epoch: the own chains, written before their counters are used, and
 * the rest, written less often. A function returns when the store has it. What the store refuses is thrown, as in
 * [SecretStore].
 */
interface GroupKeyStore {
    /** Erases every epoch but [ids], those that the tables have. An index that is damaged is written anew from them. */
    suspend fun keepOnly(ids: Set<GroupEpochId>)

    /**
     * Null when there is none, or it is not whole: a crash between its two entries, or damage, also when the key store
     * cannot open it. Only a lock is thrown: after it the entry is there.
     */
    suspend fun read(id: GroupEpochId): StoredGroupKeys?

    suspend fun create(id: GroupEpochId, keys: StoredGroupKeys)

    suspend fun putOwn(id: GroupEpochId, own: OwnChains)

    suspend fun putOthers(id: GroupEpochId, keys: StoredGroupKeys)

    suspend fun delete(ids: Collection<GroupEpochId>)
}

/**
 * A wipe erases the whole store ([ErasableSecretStore.erase]), the identity with it. A write that was on its way then
 * must leave nothing behind it: each looks for the identity before it and after it, and takes back what it wrote when
 * that is gone. From then on this store writes nothing, also when there is a new identity: it ends with a
 * [CancellationException], as the sealed database does.
 */
@SingleIn(AppScope::class)
@Inject
class DefaultGroupKeyStore(private val store: SecretStore) : GroupKeyStore {

    private val lock = Mutex()
    private var owner: String? = null

    @Volatile private var isClosed = false

    private suspend fun isOpen(): Boolean {
        val now = if (isClosed) null else store.get(DefaultKeyVault.IDENTITY_KEY)
        if (owner == null) owner = now
        if (now.isNullOrEmpty() || now != owner) isClosed = true
        return !isClosed
    }

    private suspend fun writing(ids: Collection<GroupEpochId>, write: suspend () -> Unit) {
        if (!isOpen()) throw closed()
        write()
        if (isOpen()) return
        withContext(NonCancellable) {
            for (id in ids) store.deleteKeys(id)
            // Of a new identity: only what is of this one goes.
            if (store.get(DefaultKeyVault.IDENTITY_KEY).isNullOrEmpty()) store.delete(INDEX)
            else store.put(INDEX, (store.indexOrNull().orEmpty() - ids.toSet()).encoded())
        }
        throw closed()
    }

    private fun closed() = CancellationException("the keys were erased by the emergency wipe")

    /** Every epoch that may have an entry. */
    suspend fun epochs(): Set<GroupEpochId> = lock.withLock { store.index() }

    override suspend fun keepOnly(ids: Set<GroupEpochId>) = lock.withLock {
        val index = store.indexOrNull()
        if (index == ids) return@withLock
        writing(ids) {
            for (id in index.orEmpty() - ids) store.deleteKeys(id)
            store.put(INDEX, ids.encoded())
        }
    }

    override suspend fun read(id: GroupEpochId): StoredGroupKeys? {
        val own = store.getOrNull(id.own()) ?: return null
        val rest = store.getOrNull(id.rest()) ?: return null
        return runCatching { decode(own.hexToBytes(), rest.hexToBytes()) }.getOrNull()
    }

    override suspend fun create(id: GroupEpochId, keys: StoredGroupKeys) = lock.withLock {
        // The index first: an entry it does not name would outlive the group.
        writing(listOf(id)) {
            val index = store.index()
            if (id !in index) store.put(INDEX, (index + id).encoded())
            store.put(id.rest(), encodeRest(keys))
            store.put(id.own(), encode(keys.own))
        }
    }

    override suspend fun putOwn(id: GroupEpochId, own: OwnChains) =
        writing(listOf(id)) { store.put(id.own(), encode(own)) }

    override suspend fun putOthers(id: GroupEpochId, keys: StoredGroupKeys) =
        writing(listOf(id)) { store.put(id.rest(), encodeRest(keys)) }

    override suspend fun delete(ids: Collection<GroupEpochId>) = lock.withLock {
        val gone = ids.toSet()
        if (gone.isEmpty()) return@withLock
        writing(gone) {
            val index = store.index()
            for (id in gone) store.deleteKeys(id)
            if (index.any { it in gone }) store.put(INDEX, (index - gone).encoded())
        }
    }

    // version(1) content(36) state(36) then K(32) or nothing
    private fun encode(own: OwnChains): String =
        (byteArrayOf(VERSION) + encode(own.chains) + (own.epochKey ?: ByteArray(0))).toHex()

    // version(1) tag(32) head(32) then index(1) content(36) state(36) for each
    private fun encodeRest(keys: StoredGroupKeys): String =
        keys.others.entries
            .fold(byteArrayOf(VERSION) + keys.tagKey + keys.headKey) { all, (index, chains) ->
                all + index.toByte() + encode(chains)
            }
            .toHex()

    private fun encode(chains: MemberChains) = encode(chains.content) + encode(chains.state)

    private fun encode(key: ChainKey) = ByteArray(4) { (key.counter ushr (24 - 8 * it)).toByte() } + key.encoded()

    private fun decode(own: ByteArray, rest: ByteArray): StoredGroupKeys {
        require(own[0] == VERSION && rest[0] == VERSION)
        require(own.size == 1 + CHAINS || own.size == 1 + CHAINS + KEY)
        require((rest.size - 1 - 2 * KEY) % (1 + CHAINS) == 0)
        val others =
            (1 + 2 * KEY until rest.size step 1 + CHAINS).associate { at ->
                (rest[at].toInt() and 0xFF) to chains(rest, at + 1)
            }
        return StoredGroupKeys(
            tagKey = rest.copyOfRange(1, 1 + KEY),
            headKey = rest.copyOfRange(1 + KEY, 1 + 2 * KEY),
            own = OwnChains(chains(own, 1), own.copyOfRange(1 + CHAINS, own.size).takeIf { it.isNotEmpty() }),
            others = others,
        )
    }

    private fun chains(from: ByteArray, at: Int) = MemberChains(chain(from, at), chain(from, at + 4 + KEY))

    private fun chain(from: ByteArray, at: Int): ChainKey {
        val counter = (0 until 4).fold(0L) { value, i -> (value shl 8) or (from[at + i].toLong() and 0xFF) }
        return ChainKey(counter, from.copyOfRange(at + 4, at + 4 + KEY))
    }

    private companion object {
        const val VERSION: Byte = 1
        const val KEY = GroupEpochKeys.KEY_SIZE
        const val CHAINS = 2 * (4 + KEY)
    }
}

private const val INDEX = "group.index"

private fun GroupEpochId.own() = "group.$groupId.$epoch.own"

private fun GroupEpochId.rest() = "group.$groupId.$epoch"

private fun Set<GroupEpochId>.encoded() = joinToString(",") { "${it.groupId}.${it.epoch}" }

private suspend fun SecretStore.index(): Set<GroupEpochId> = parseIndex(get(INDEX))

/** Null: it is damaged. */
private suspend fun SecretStore.indexOrNull(): Set<GroupEpochId>? = openOr(null) { index() }

private suspend fun SecretStore.getOrNull(key: String): String? = openOr(null) { get(key) }

/** [damaged] for what does not open today and will not tomorrow. A lock passes, so it is thrown. */
private inline fun <T> openOr(damaged: T, read: () -> T): T =
    try {
        read()
    } catch (e: SecretsLockedException) {
        throw e
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        damaged
    }

private fun parseIndex(entry: String?): Set<GroupEpochId> =
    entry.orEmpty().split(',').mapNotNullTo(LinkedHashSet()) { entry ->
        val epoch = entry.substringAfter('.', "").toLongOrNull() ?: return@mapNotNullTo null
        GroupEpochId(entry.substringBefore('.'), epoch)
    }

private suspend fun SecretStore.deleteKeys(id: GroupEpochId) {
    delete(id.own())
    delete(id.rest())
}
