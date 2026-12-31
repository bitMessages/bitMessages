package com.yet1other.bit.database.storage

import com.yet1other.bit.database.storage.model.RemovedContent
import com.yet1other.bit.database.storage.model.StorageAmounts

/**
 * The space that photos, voice notes and files take, and letting them go from this phone (ADR-063). Storage.sq decides
 * what may go. The message stays, nobody is told, and the files on the disk go after their rows, by the list of
 * [com.yet1other.bit.database.file.FileDao.left].
 */
interface StorageDao {
    suspend fun amounts(): StorageAmounts

    /**
     * Lets go of up to [BATCH] contents of [kind], in one short transaction, so that a message from the air does not
     * wait.
     */
    suspend fun removeBatch(kind: String): RemovedContent

    /**
     * As [removeBatch] for the private chats, of what counts from before [before]. That is given what stands under
     * [setting] in the same transaction, so a period the user just took back removes nothing more. Null: nothing goes.
     */
    suspend fun removeBatchBefore(setting: String, before: (value: String?) -> Long?): RemovedContent

    /**
     * Gives free pages of the database back to the phone, in small steps. After each one the database is free for as
     * long as the step took, so a write that waits goes first. Nothing when there are fewer than [atLeast].
     */
    suspend fun giveBack(atLeast: Long = 1)

    companion object {
        /** At most 2 MiB of photos. */
        const val BATCH = 16L

        /** 4 MiB in pages of 4 KiB: under it the database uses them again itself. */
        const val WORTH_GIVING_BACK = 1_024L
    }
}
