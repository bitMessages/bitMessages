package com.yet1other.bit.notifications

import com.yet1other.bit.common.Log
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The broadcast of one notification action (ADR-058). While it lasts the system keeps the process, so [finish] comes
 * when all the work is done, once, and after 8 s at the latest: the system ends a process whose receiver takes 10 s.
 * The work goes on after that, in what time the process has. Main thread.
 */
class ActionBroadcast(
    private val scope: CoroutineScope,
    /** A PIN or a finger is due. Not whether the lock screen is in front: it still is after the unlock. */
    private val locked: () -> Boolean,
    private val finish: () -> Unit,
    time: TimeSource = TimeSource.Monotonic,
) {
    private val began = time.markNow()

    /**
     * Runs every part of [work], or [refused] alone on a phone that is still locked after [unlockLimit]: the system
     * sends the action in the middle of the unlock it asked for, when the phone still counts as locked. Each calls its
     * `done` when it is over.
     */
    fun answer(unlockLimit: Duration, refused: (done: () -> Unit) -> Unit, work: List<(done: () -> Unit) -> Unit>) {
        var finished = false
        val finishOnce = {
            if (!finished) {
                finished = true
                finish()
            }
        }
        val limit = scope.launch {
            delay(LIMIT)
            finishOnce()
        }
        scope.launch {
            withTimeoutOrNull(unlockLimit) { while (locked()) delay(STEP) }
            val parts = if (locked()) listOf(refused) else work
            parts.map { part -> CompletableDeferred<Unit>().also { over -> part { over.complete(Unit) } } }.awaitAll()
            limit.cancel()
            finishOnce()
        }
    }

    /**
     * For a part of the work that needs what the launch gives: [act] gets it, or null when [ask] has no answer in time.
     * The launch may take longer than a broadcast lasts, and somebody who typed a reply must hear that it is lost while
     * there is time to say so.
     */
    fun <T : Any> withLaunch(ask: suspend () -> T?, act: (T?) -> Unit) {
        scope.launch { act(withTimeoutOrNull(LAUNCH_LIMIT - began.elapsedNow()) { ask() }) }
    }

    /**
     * For a part of the work that has to [tell] the user something. [done] runs once, after it, also when it cannot be
     * told.
     */
    fun telling(done: () -> Unit, tell: suspend () -> Unit) {
        scope.launch {
            try {
                tell()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The class alone: the message may name a file.
                Log.w(TAG, "the user could not be told: ${e::class.simpleName}")
            } finally {
                done()
            }
        }
    }

    private companion object {
        const val TAG = "ActionBroadcast"

        val LIMIT = 8.seconds

        /** From the start of the broadcast. */
        val LAUNCH_LIMIT = 7.seconds
        val STEP = 100.milliseconds
    }
}
