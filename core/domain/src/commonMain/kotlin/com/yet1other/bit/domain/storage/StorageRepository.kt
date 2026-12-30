package com.yet1other.bit.domain.storage

import com.yet1other.bit.domain.storage.model.ClearedContent
import com.yet1other.bit.domain.storage.model.FileDownloads
import com.yet1other.bit.domain.storage.model.MediaKeeping
import com.yet1other.bit.domain.storage.model.StorageUsage
import com.yet1other.bit.domain.storage.model.StoredAmount
import com.yet1other.bit.domain.storage.model.StoredKind
import kotlinx.coroutines.flow.Flow

/** C10 Data and storage (ADR-063). */
interface StorageRepository {
    /**
     * Counts now, or once a [clear] that runs has ended. Read when the page opens and after a [clear], not kept up to
     * date.
     */
    suspend fun usage(): StorageUsage

    /**
     * Removes the content of [kinds] from this phone for good. The messages stay and say "Removed from this phone";
     * nobody else is told, and nothing of it is asked for again. What is not [StoredAmount.clearable] stays. A kind
     * that the phone refuses does not stop the others, and it does not throw then: what went is gone and is counted. It
     * goes on when the caller has left.
     */
    suspend fun clear(kinds: Set<StoredKind>): ClearedContent

    val keeping: Flow<MediaKeeping>

    /**
     * A shorter period removes what is older at once, unless the clock has just jumped: then the next sweep does
     * (ADR-063).
     */
    suspend fun setKeeping(keeping: MediaKeeping)

    val fileDownloads: Flow<FileDownloads>

    /** Holds for files offered from now on. */
    suspend fun setFileDownloads(downloads: FileDownloads)

    /** Packets passed on for other people since the app started. */
    val passedOn: Flow<Long>
}
