package com.yet1other.bit.media.space

import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.file.FileLimits
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * The room left on this phone (ADR-049 §4): with less than [FileLimits.MIN_FREE_BYTES] no photo and no file is
 * received. [bytes] is what this app may still write; it blocks for a moment and may throw.
 */
class FreeSpace(private val dispatcher: CoroutineDispatcher, private val bytes: () -> Long) {

    /** For the user to read: null when it cannot be told. */
    suspend fun left(): Long? = withContext(dispatcher) { runCatching { bytes() }.getOrNull() }

    /**
     * Also with [more] bytes to come. True when it cannot be told: a disk that is really full refuses the write itself.
     */
    fun isEnough(more: Long = 0): Boolean = runCatching {
        bytes() - more >= FileLimits.MIN_FREE_BYTES
    }
        .getOrElse {
            Log.w(TAG, "free space not known", it)
            true
        }

    /**
     * True while there is too little. Asked every [CHECK_MS] while it is collected: neither system tells of a change.
     */
    val isLow: Flow<Boolean> = flow {
        while (true) {
            emit(!isEnough())
            delay(CHECK_MS)
        }
    }
        .distinctUntilChanged()
        .flowOn(dispatcher)

    internal companion object {
        const val CHECK_MS = 10_000L
        private const val TAG = "FreeSpace"
    }
}
