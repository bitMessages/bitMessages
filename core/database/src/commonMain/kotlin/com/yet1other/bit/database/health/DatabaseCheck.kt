package com.yet1other.bit.database.health

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

enum class FileCondition {
    Whole,

    /** A page is not what was written, or says something that cannot be. */
    Damaged,

    /** It could not be read to the end: an I/O error, a lock, no memory. That says nothing about the file. */
    Unknown,
}

/**
 * Reads every page in use of `app.db`, over a read-only connection of its own that changes nothing: `PRAGMA
 * quick_check`. It reads the log too, in one snapshot, while the app goes on writing. SQLCipher compares the HMAC of
 * each page on the way, so also one byte of a text is seen. Not [PAGE_CHECK] alone: that one reads the file without the
 * log, and cannot be stopped. A free page is not read, and nothing reads it before it is written.
 *
 * It takes seconds for a large file, so it runs only after an error, or when the user asks. A cancelled one stops at
 * once, but not in [PAGE_CHECK]; the wipe waits for neither.
 */
fun interface DatabaseCheck {
    suspend fun read(): FileCondition
}

/** What was read wrong once may be right the next time, so damage counts only when a new connection finds it again. */
suspend fun DatabaseCheck.readTwice(): FileCondition {
    val first = read()
    if (first != FileCondition.Damaged) return first
    delay(AGAIN_MILLIS)
    return read()
}

private const val AGAIN_MILLIS = 5_000L

/** The first error is enough. */
internal const val QUICK_CHECK = "PRAGMA quick_check(1)"

/**
 * Tells a page that is wrong from one that cannot be read, which [QUICK_CHECK] does not always do. It reads the whole
 * file, without the log, and cannot be stopped.
 */
internal const val PAGE_CHECK = "PRAGMA cipher_integrity_check"

/**
 * [answer]: the row of [QUICK_CHECK]. A page that could not be read is a row too: with the code of the error in it, or
 * as "failed to get page". The row about the map of the pages is the same for both: it comes for that page itself, and
 * for the last page of a long text or a photo when it is wrong. Only then [pages] is asked for the rows of
 * [PAGE_CHECK].
 */
internal fun conditionOf(answer: String?, pages: () -> List<String?>): FileCondition =
    when {
        answer == null -> FileCondition.Unknown
        answer == "ok" -> FileCondition.Whole
        "failed to get page" in answer -> FileCondition.Unknown
        "Failed to read ptrmap" in answer ->
            if (pages().any { it?.startsWith("HMAC verification failed") == true }) FileCondition.Damaged
            else FileCondition.Unknown
        ERROR_CODE.findAll(answer).any { it.groupValues[1].toInt() and 0xFF !in DAMAGE } -> FileCondition.Unknown
        else -> FileCondition.Damaged
    }

/** The condition when the check itself ended with the error [code], by the name SQLite has for it. */
internal fun conditionOfError(code: String): FileCondition =
    if (isDamage(code)) FileCondition.Damaged else FileCondition.Unknown

/** The key was right before, so "not a database" is a damaged first page. */
internal fun isDamage(code: String): Boolean = code.startsWith("SQLITE_CORRUPT") || code.startsWith("SQLITE_NOTADB")

/** [read] blocks a thread of [io]. When the caller is cancelled, [stop] ends it, from another thread. */
internal suspend fun <T> stoppable(io: CoroutineDispatcher, stop: () -> Unit, read: () -> T): T = coroutineScope {
    val reading = async(io) { read() }
    try {
        reading.await()
    } catch (e: CancellationException) {
        stop()
        throw e
    }
}

private val ERROR_CODE = Regex("""error code[ =](\d{1,5})""")

/** SQLITE_CORRUPT and SQLITE_NOTADB. */
private val DAMAGE = setOf(11, 26)
