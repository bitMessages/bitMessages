package com.yet1other.bit.feature.tab.settings

import com.yet1other.bit.domain.storage.FileDownloads
import com.yet1other.bit.domain.storage.MediaKeeping
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.domain.storage.StorageRepository
import com.yet1other.bit.domain.storage.StorageUsage
import com.yet1other.bit.domain.storage.StoredAmount
import com.yet1other.bit.domain.storage.StoredKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/** [clear] takes what is clearable of a kind, as the real one does. */
internal class FakeStorage(vararg kinds: Pair<StoredKind, StoredAmount>) : StorageRepository {
    var usage = StorageUsage(mapOf(*kinds), other = 100, free = 21_000_000_000, largest = emptyList())

    /** No room left on the phone, or a file that is broken: every call throws. */
    var broken = false
    var reads = 0
    val cleared = mutableListOf<Set<StoredKind>>()

    /** Set: [clear] waits for it. */
    var hold: CompletableDeferred<Unit>? = null

    override suspend fun usage(): StorageUsage {
        reads++
        if (broken) throw NotStoredException(IllegalStateException())
        return usage
    }

    override suspend fun clear(kinds: Set<StoredKind>): Long {
        cleared += kinds
        hold?.await()
        if (broken) throw NotStoredException(IllegalStateException())
        val gone = usage.kinds.filterKeys { it in kinds }.values.sumOf { it.clearable }
        usage = usage.copy(
            kinds = usage.kinds.mapValues { (kind, amount) -> if (kind in kinds) StoredAmount(amount.bytes - amount.clearable, 0) else amount }.filterValues { it.bytes > 0 },
            largest = emptyList(),
        )
        return gone
    }

    override val keeping = MutableStateFlow(MediaKeeping.Forever)
    override suspend fun setKeeping(keeping: MediaKeeping) {
        if (broken) throw NotStoredException(IllegalStateException())
        this.keeping.value = keeping
    }

    override val fileDownloads = MutableStateFlow(FileDownloads.AfterTap)
    override suspend fun setFileDownloads(downloads: FileDownloads) {
        if (broken) throw NotStoredException(IllegalStateException())
        fileDownloads.value = downloads
    }

    override val passedOn = MutableStateFlow(0L)
}
