package com.yet1other.bit.database.failure

import com.yet1other.bit.common.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/*
 * What a job of the core does when the database refuses (a full disk, SQLITE_BUSY, an I/O error). No scope of the app has a
 * handler, so an exception that leaves a `launch` ends the app, and one that leaves a collector or a worker ends it for good.
 * Such code calls the database through this file. A repository or DAO function that a caller waits for throws instead:
 * the caller must learn that nothing was stored.
 */

/**
 * [call], or a failure once it was logged: [operation] and the code of the error, never its message (it can hold SQL). A
 * cancellation goes on, also the one of a sealed `DatabaseGate`.
 */
suspend fun <T> databaseCall(operation: String, onFailure: () -> Unit = {}, call: suspend () -> T): Result<T> = try {
    Result.success(call())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    reportFailure(operation, e, onFailure)
    Result.failure(e)
}

/** [call] again and again, with a growing pause, until the database takes it. For work the app cannot go on without. */
suspend fun <T> databaseCallUntilDone(operation: String, onFailure: () -> Unit = {}, call: suspend () -> T): T {
    var attempt = 0
    while (true) {
        val result = databaseCall(operation, onFailure, call)
        if (result.isSuccess) return result.getOrThrow()
        delay(databasePauseMs(attempt++))
    }
}

/** A query flow that starts anew after a failed read. */
fun <T> Flow<T>.readAgain(operation: String, onFailure: () -> Unit = {}): Flow<T> = retryWhen { e, attempt ->
    if (e is CancellationException || e !is Exception) return@retryWhen false
    reportFailure(operation, e, onFailure)
    delay(databasePauseMs(attempt.coerceAtMost(MAX_DOUBLINGS.toLong()).toInt()))
    true
}

/** The pause before try [attempt] + 2: 1 s, 2 s, 4 s ... 60 s. */
fun databasePauseMs(attempt: Int): Long = minOf(1_000L shl attempt.coerceIn(0, MAX_DOUBLINGS), MAX_PAUSE_MS)

/**
 * Writes that nobody asks for a second time (the state of a message whose ack came, a peer's read mark). [put] writes; one
 * that fails is kept and written again, with a growing pause, until it is stored or a newer one of its key replaces it. Only
 * the newest per key is kept, so what is kept is bounded by the keys, and [write] must not need the ones before it. One write
 * at a time: an older one never lands after a newer one. What is kept goes with the process.
 */
class UntilStored<K : Any, V : Any>(
    private val scope: CoroutineScope,
    private val operation: String,
    private val onFailure: () -> Unit = {},
    private val write: suspend (K, V) -> Unit,
) {
    private val turn = Mutex()
    private val kept = LinkedHashMap<K, V>()
    private var retrying = false

    suspend fun put(key: K, value: V) = turn.withLock {
        kept.remove(key)
        if (databaseCall(operation, onFailure) { write(key, value) }.isSuccess) return@withLock
        kept[key] = value
        if (!retrying) {
            retrying = true
            scope.launch { retry() }
        }
    }

    private suspend fun retry() {
        var attempt = 0
        var left = true
        while (left) {
            delay(databasePauseMs(attempt++))
            left = turn.withLock {
                // Each of them: one that can never be stored does not hold back the others.
                for ((key, value) in kept.toList()) {
                    if (databaseCall(operation, onFailure) { write(key, value) }.isSuccess) kept.remove(key)
                }
                kept.isNotEmpty().also { retrying = it }
            }
        }
    }
}

/** The SQLite error code for a log, or the kind of exception when there is none. */
internal fun Exception.databaseCode(): String =
    platformDatabaseCode() ?: message?.let { CODE.find(it)?.value } ?: this::class.simpleName ?: "unknown"

/** The code when the platform's exception has it in a field of its own. */
internal expect fun Exception.platformDatabaseCode(): String?

private fun reportFailure(operation: String, e: Exception, onFailure: () -> Unit) {
    onFailure()
    Log.w(TAG, "$operation failed: ${e.databaseCode()}")
}

private const val TAG = "Database"
private const val MAX_DOUBLINGS = 6
private const val MAX_PAUSE_MS = 60_000L

/** In the messages of Android's and JDBC's exceptions. */
private val CODE = Regex("SQLITE_[A-Z_]+")
