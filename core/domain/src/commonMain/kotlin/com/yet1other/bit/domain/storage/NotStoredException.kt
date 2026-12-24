package com.yet1other.bit.domain.storage

/**
 * The phone could not store or read something: most often it has no room left. Every repository function that writes throws
 * this one, and nothing else, when the database or a file refuses. Nothing of that call was stored.
 *
 * The caller says so to the person ("Not saved") and goes on. It never catches a wider type for this: a programming error
 * must stay visible, and a `CancellationException` always goes on.
 */
class NotStoredException(cause: Throwable) : Exception("not stored", cause)

/** [block], or [onNotStored] when the phone could not store. Any other exception goes on. */
inline fun storing(onNotStored: () -> Unit, block: () -> Unit) {
    try {
        block()
    } catch (_: NotStoredException) {
        onNotStored()
    }
}
