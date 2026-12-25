package com.yet1other.bit.media.space

import com.yet1other.bit.common.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * The room left on this phone (ADR-049 §4): with less than [MIN_BYTES] no photo and no file is received. [bytes] is what this app may still
 * write; it blocks for a moment and may throw.
 */
class FreeSpace(private val dispatcher: CoroutineDispatcher, private val bytes: () -> Long) {

    /** Also when it cannot be told: a disk that is really full refuses the write itself. */
    fun isEnough(): Boolean = runCatching { bytes() >= MIN_BYTES }.getOrElse {
        Log.w(TAG, "free space not known", it)
        true
    }

    /** True while there is too little. Asked every [CHECK_MS] while it is collected: neither system tells of a change. */
    val isLow: Flow<Boolean> = flow {
        while (true) {
            emit(!isEnough())
            delay(CHECK_MS)
        }
    }.distinctUntilChanged().flowOn(dispatcher)

    companion object {
        const val MIN_BYTES = 200L * 1024 * 1024
        internal const val CHECK_MS = 10_000L
        private const val TAG = "FreeSpace"
    }
}
