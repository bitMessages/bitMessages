package com.yet1other.bit.data.storage

import com.yet1other.bit.database.failure.databaseCall
import com.yet1other.bit.database.file.FileDao
import com.yet1other.bit.database.storage.RemovedContent
import com.yet1other.bit.database.storage.StorageDao
import com.yet1other.bit.domain.storage.MediaKeeping
import com.yet1other.bit.media.file.FileStore
import com.yet1other.bit.messaging.file.deleteLeft
import dev.zacsweers.metro.Inject

/** Runs at every start of the app and every few hours after it. */
internal fun interface StorageSweep {
    suspend fun sweep(nowMs: Long)
}

/**
 * Lets photos, voice notes and files go from this phone (ADR-063 §3), for a clear and for a keep period: the rows in small batches, then the files,
 * then the pages of the database. The process may end between any two of them; the next [sweep], which is at the start, goes on from there.
 */
@Inject
internal class ContentRetention(
    private val storage: StorageDao,
    private val files: FileDao,
    private val store: FileStore,
) : StorageSweep {
    /** Everything of [kinds] ([com.yet1other.bit.database.storage.ContentKind]) that may go. The bytes that went. */
    suspend fun clear(kinds: Collection<String>): Long {
        var bytes = 0L
        try {
            for (kind in kinds) bytes += batches { storage.removeBatch(kind) }
        } finally {
            // Also of what went before a batch that the database refused.
            finish(removed = bytes > 0)
        }
        return bytes
    }

    /** What the user's period says at [nowMs], which each batch reads anew. */
    override suspend fun sweep(nowMs: Long) {
        var bytes = 0L
        databaseCall("remove what is older than the user keeps") {
            bytes = batches { storage.removeBatchBefore(KEY) { keepingOf(it).period?.let { period -> nowMs - period.inWholeMilliseconds } } }
        }
        finish(removed = bytes > 0)
    }

    private suspend fun batches(next: suspend () -> RemovedContent): Long {
        var bytes = 0L
        while (true) {
            val batch = next()
            if (batch.items == 0) return bytes
            bytes += batch.bytes
        }
    }

    /** What is refused here the next sweep does: the content cannot be read any more. */
    private suspend fun finish(removed: Boolean) {
        databaseCall("delete the removed files") { store.deleteLeft(files) }
        databaseCall("give space back") { storage.giveBack(atLeast = if (removed) 1 else StorageDao.WORTH_GIVING_BACK) }
    }

    companion object {
        /** The row of `setting`. */
        const val KEY = "media_keeping"

        /** What cannot be read removes nothing. */
        fun keepingOf(value: String?): MediaKeeping = MediaKeeping.entries.firstOrNull { valueOf(it) == value } ?: MediaKeeping.Forever

        fun valueOf(keeping: MediaKeeping): String = when (keeping) {
            MediaKeeping.Forever -> "forever"
            MediaKeeping.Month -> "month"
            MediaKeeping.Week -> "week"
            MediaKeeping.ThreeDays -> "three_days"
        }
    }
}
