package com.yet1other.bit.wipe

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The calls to one store of keys, which may answer late or never: KSafe blocks its thread while the Keystore or the
 * Keychain works, and no time limit can end that. So each call runs in a scope of its own and only the wait for it
 * ends. What was left behind may still land at any time, and must not hit the keys that a later start makes:
 * - [inTurn] waits until every older call is over;
 * - an erase that went through ([erase]) has outlived every older call.
 *
 * On [Dispatchers.IO], which still has threads when some of them hang.
 *
 * One per store and process, for all that changes the store without a graph: the launch and the wipe.
 */
internal class StoreCalls {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = MutableStateFlow(emptyList<Job>())

    /** A call that was left behind, or one that runs, is not over yet. */
    val hangs: Boolean
        get() = running.value.any { !it.isCompleted }

    /**
     * [call] after every older one. Null when there is no answer in [millis]; a call that did not start by then never
     * does.
     */
    suspend fun <T : Any> inTurn(millis: Long, call: suspend () -> T): T? {
        val left = CompletableDeferred<Unit>()
        return within(millis) { older ->
                older.joinAll()
                if (left.isCompleted) null else call()
            }
            .also { if (it == null) left.complete(Unit) }
    }

    /** [call] at once: it only reads, so its late answer, which nobody gets, does no harm, and nothing waits for it. */
    suspend fun <T : Any> reading(millis: Long, call: suspend () -> T): T? {
        val answer = scope.async { call() }
        return wait(millis) { answer.await() }
    }

    /**
     * [call] at once, also beside a call that hangs, since the key may go all the same. When there was one, again after
     * its end: it may have stored a key. False when all that took longer than [millis].
     */
    suspend fun erase(millis: Long, call: suspend () -> Unit): Boolean =
        within(millis) { older ->
            val late = older.filterNot { it.isCompleted }
            call()
            if (late.isNotEmpty()) {
                late.joinAll()
                call()
            }
        } != null

    private suspend fun <T : Any> within(millis: Long, body: suspend (older: List<Job>) -> T?): T? {
        var older = emptyList<Job>()
        val job = scope.async(start = CoroutineStart.LAZY) { body(older) }
        older = running.getAndUpdate { all -> all.filterNot { it.isCompleted } + job }
        job.start()
        return wait(millis) { job.await() }
    }

    private suspend fun <T : Any> wait(millis: Long, answer: suspend () -> T?): T? =
        withContext(Dispatchers.IO) { withTimeoutOrNull(millis) { answer() } }
}
