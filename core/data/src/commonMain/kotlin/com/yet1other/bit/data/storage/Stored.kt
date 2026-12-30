package com.yet1other.bit.data.storage

import com.yet1other.bit.database.failure.isDatabaseRefusal
import com.yet1other.bit.database.failure.readAgain
import com.yet1other.bit.domain.storage.NotStoredException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.first

/**
 * The body of every repository function a caller waits for: what the database refused leaves as [NotStoredException],
 * the one failure the features know. A cancellation (also of a database sealed for the wipe) and a mistake of ours go
 * on as they are.
 */
internal suspend fun <T> stored(call: suspend () -> T): T =
    try {
        call()
    } catch (e: Exception) {
        throw if (e.isDatabaseRefusal()) NotStoredException(e) else e
    }

/**
 * What a screen collects: a read the database refused is done again, with a growing pause, and the screen keeps what it
 * shows or gets [meanwhile].
 */
internal fun <T> Flow<T>.shown(operation: String, meanwhile: suspend FlowCollector<T>.() -> Unit = {}): Flow<T> =
    Shown(this, readAgain(operation, meanwhile = meanwhile))

private class Shown<T>(val once: Flow<T>, again: Flow<T>) : Flow<T> by again

/**
 * The value now, for a function a caller waits for: a refused read of a [shown] flow fails it instead of holding it up.
 */
internal suspend fun <T> Flow<T>.now(): T = ((this as? Shown<T>)?.once ?: this).first()
