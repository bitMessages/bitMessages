package com.yet1other.bit.data.storage

/** Runs at every start of the app and every few hours after it. */
internal interface StorageSweep {
    /** False: the clock jumped, and nothing was removed. The next one is due in an hour then. */
    suspend fun sweep(nowMs: Long): Boolean

    /**
     * After a [sweep], when nobody waits for the database: gives its free pages back to the phone, if there are enough
     * of them.
     */
    suspend fun giveBack()
}
