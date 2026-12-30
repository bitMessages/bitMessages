package com.yet1other.bit.database.failure

import com.yet1other.bit.common.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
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
 * [call], or a failure once it was logged: [operation] and the code of the error, never its message (it can hold SQL).
 * A cancellation goes on, also the one of a sealed `DatabaseGate`.
 */
suspend fun <T> databaseCall(operation: String, onFailure: () -> Unit = {}, call: suspend () -> T): Result<T> =
    try {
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

/**
 * A query flow that starts anew after a read the database refused ([isDatabaseRefusal]). The pause grows while nothing
 * is read and starts at 1 s again after a value. Any other exception goes on. [meanwhile] can emit what counts while
 * nothing can be read; that is no value read, so the pause goes on growing.
 */
fun <T> Flow<T>.readAgain(
    operation: String,
    onFailure: () -> Unit = {},
    meanwhile: suspend FlowCollector<T>.() -> Unit = {},
): Flow<T> = flow {
    var attempt = 0
    emitAll(
        onEach { attempt = 0 }
            .retryWhen { e, _ ->
                if (e !is Exception || !e.isDatabaseRefusal()) return@retryWhen false
                reportFailure(operation, e, onFailure)
                meanwhile()
                delay(databasePauseMs(attempt++))
                true
            },
    )
}

/**
 * Whether the database could not do what it was asked: no room, an I/O error, a lock, a damaged file. Not a statement
 * that is wrong itself (a constraint, a missing table, a misuse), nor any other exception. SQLITE_NOTADB is not one
 * either: SQLCipher says it for a wrong key, and a query that waits for a better answer would hide that for ever. The
 * next launch then shows what is wrong (ADR-006).
 */
fun Exception.isDatabaseRefusal(): Boolean =
    this !is CancellationException &&
        // SQLite ended the transaction itself, which it does after such an error only, and the driver's ROLLBACK then
        // hid that error.
        (message?.contains(ROLLED_BACK) == true || databaseCode().let { code -> REFUSALS.any(code::startsWith) })

/** The pause before try [attempt] + 2: 1 s, 2 s, 4 s ... 60 s. */
fun databasePauseMs(attempt: Int): Long = minOf(1_000L shl attempt.coerceIn(0, MAX_DOUBLINGS), MAX_PAUSE_MS)

/**
 * Writes that nobody asks for a second time (the state of a message whose ack came, a peer's read mark). [put] writes;
 * one that fails is kept and written again, with a growing pause, until it is stored or a newer one of its key replaces
 * it. Only the newest per key is kept, so what is kept is bounded by the keys, and [write] must not need the ones
 * before it. [newer] is for a key whose kept value may be worth more than the next one. One write at a time: an older
 * one never lands after a newer one. What is kept goes with the process.
 */
class UntilStored<K : Any, V : Any>(
    private val scope: CoroutineScope,
    private val operation: String,
    private val onFailure: () -> Unit = {},
    private val newer: (kept: V, next: V) -> V = { _, next -> next },
    private val write: suspend (K, V) -> Unit,
) {
    private val turn = Mutex()
    private val kept = LinkedHashMap<K, V>()
    private var retrying = false

    suspend fun put(key: K, value: V) = turn.withLock {
        val latest = kept.remove(key)?.let { newer(it, value) } ?: value
        if (databaseCall(operation, onFailure) { write(key, latest) }.isSuccess) return@withLock
        kept[key] = latest
        if (!retrying) {
            retrying = true
            scope.launch { retry() }
        }
    }

    /** Writes what is kept now, for a caller whose own write must come after it. What fails again stays kept. */
    suspend fun writeKept() = turn.withLock { writeAll() }

    private suspend fun retry() {
        var attempt = 0
        var left = true
        while (left) {
            delay(databasePauseMs(attempt++))
            left = turn.withLock {
                writeAll()
                kept.isNotEmpty().also { retrying = it }
            }
        }
    }

    /** Each of them: one that can never be stored does not hold back the others. */
    private suspend fun writeAll() {
        for ((key, value) in kept.toList()) {
            if (databaseCall(operation, onFailure) { write(key, value) }.isSuccess) kept.remove(key)
        }
    }
}

/** The SQLite error code for a log, or the kind of exception when there is none. */
internal fun Exception.databaseCode(): String =
    platformDatabaseCode() ?: codeInMessage() ?: this::class.simpleName ?: "unknown"

internal fun Exception.codeInMessage(): String? = message?.let { CODE.find(it)?.value }

/** The code when the platform's exception has it in a field of its own. */
internal expect fun Exception.platformDatabaseCode(): String?

private fun reportFailure(operation: String, e: Exception, onFailure: () -> Unit) {
    onFailure()
    Log.w(TAG, "$operation failed: ${e.databaseCode()}")
}

private const val TAG = "Database"
private const val MAX_DOUBLINGS = 6
private const val MAX_PAUSE_MS = 60_000L

private const val ROLLED_BACK = "no transaction is active"

private val REFUSALS =
    listOf(
        "SQLITE_FULL",
        "SQLITE_IOERR",
        "SQLITE_BUSY",
        "SQLITE_LOCKED",
        "SQLITE_READONLY",
        "SQLITE_CANTOPEN",
        "SQLITE_PERM",
        "SQLITE_NOMEM",
        "SQLITE_CORRUPT",
        "SQLITE_PROTOCOL",
        "SQLITE_INTERRUPT",
    )

/** In the messages of Android's and JDBC's exceptions. */
private val CODE = Regex("SQLITE_[A-Z_]+")
