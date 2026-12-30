package com.yet1other.bit.vault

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
