package com.yet1other.bit.wipe

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.domain.wipe.WipeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The emergency wipe (architecture §3.7). The hold is timed here, so the screen only reports press and release; a
 * completed hold starts the erase in [scope], which a closed screen cannot cancel. Once the erase has started there is
 * no way back: a release is ignored.
 *
 * The time is that of [clock] since the press. The ticks only show it, so late ones on a slow phone make the ring jump
 * but the hold no longer. The countdown of the title runs the same way and ends in the same erase. Hold and countdown
 * share [timer], so only one of them can run.
 *
 * A release before the end wins even when the main thread was busy over the end and got to the timer first: see
 * [letWaitingInputIn].
 *
 * After a wipe that finished, [afterWipe] takes the app to C1 with no sign of a wipe (a restart, or a new graph), and
 * the state goes back to [WipeState.Idle]. [resumeIfMarked] runs the same steps at launch, before the app opens the
 * vault or the database, when a wipe did not finish (a crash, a kill, a failed step).
 *
 * Call [holdStarted], [holdReleased], [countdownStarted] and [countdownCancelled] from the main thread; [scope] runs
 * the timer and the erase there too, so a cancel at the end comes either before the erase or after it, never beside it.
 */
class DefaultWipeService(
    private val marker: WipeMarker,
    steps: WipeSteps,
    private val scope: CoroutineScope,
    private val clock: MonotonicClock,
    private val afterWipe: suspend () -> Unit,
) : WipeService {

    private val eraser = WipeEraser(marker, steps)
    private val mutableState = MutableStateFlow<WipeState>(WipeState.Idle)
    private var timer: Job? = null

    /** What a release goes back to: the failed screen after a failed wipe, "Erase everything?" otherwise. */
    private var resting: WipeState = WipeState.Idle

    override val state: StateFlow<WipeState> = mutableState.asStateFlow()

    override fun holdStarted() {
        when (mutableState.value) {
            WipeState.Idle,
            is WipeState.Failed -> Unit
            is WipeState.Holding,
            is WipeState.CountingDown,
            is WipeState.Erasing,
            WipeState.Done -> return
        }
        mutableState.value = WipeState.Holding(0f)
        eraseAfter(WipeService.HOLD_MILLIS) { left ->
            mutableState.value = WipeState.Holding(1f - left.toFloat() / WipeService.HOLD_MILLIS)
            TICK_MILLIS
        }
    }

    override fun holdReleased() {
        if (mutableState.value !is WipeState.Holding) return
        stopTimer()
    }

    override fun countdownStarted() {
        if (mutableState.value != WipeState.Idle) return
        mutableState.value = WipeState.CountingDown(WipeService.COUNTDOWN_SECONDS)
        eraseAfter(WipeService.COUNTDOWN_SECONDS * SECOND_MILLIS) { left ->
            // The second that has begun counts whole: 5 at the start, 1 up to the end.
            val seconds = (left - 1) / SECOND_MILLIS + 1
            mutableState.value = WipeState.CountingDown(seconds.toInt())
            left - (seconds - 1) * SECOND_MILLIS
        }
    }

    override fun countdownCancelled() {
        if (mutableState.value !is WipeState.CountingDown) return
        stopTimer()
    }

    /**
     * Erases once [millis] have passed since this call. Until then [show] gets what is left (more than 0) and answers
     * how long it stays true. The last thing shown stays while [letWaitingInputIn] runs: nothing on screen says that it
     * is over before it is.
     */
    private fun eraseAfter(millis: Long, show: (left: Long) -> Long) {
        // Read here and not in the coroutine, which a busy main thread may start late.
        val end = clock.nowMs() + millis
        timer = scope.launch {
            while (true) {
                val left = end - clock.nowMs()
                if (left <= 0) break
                delay(show(left).coerceAtMost(left))
            }
            letWaitingInputIn()
            timer = null
            erase()
        }
    }

    /**
     * A main thread that was busy over the end has the timer and maybe a release waiting, in an order nobody promises.
     * So the timer steps back once more: the main thread hands out the touches that wait before it comes to a timer set
     * after them, and a release among them cancels [timer] here. If that step was late too, the main thread is still
     * busy and it is repeated, but only [SETTLE_ROUNDS] times: a phone that is always slow must still erase.
     */
    private suspend fun letWaitingInputIn() {
        repeat(SETTLE_ROUNDS) {
            val before = clock.nowMs()
            delay(SETTLE_MILLIS)
            if (clock.nowMs() - before < 2 * SETTLE_MILLIS) return
        }
    }

    private fun stopTimer() {
        timer?.cancel()
        timer = null
        mutableState.value = resting
    }

    /**
     * At launch, before the vault or the database opens: true when an unfinished wipe was found and has now finished,
     * so the app starts with nothing (C1). When a step fails again, the others ran all the same, the state stays
     * [WipeState.Failed] and the app shows the wipe screen so the user can hold again.
     */
    suspend fun resumeIfMarked(): Boolean {
        if (!marker.exists()) return false
        return runSteps()
    }

    private suspend fun erase() {
        if (!runSteps()) return
        mutableState.value = WipeState.Done
        afterWipe()
        mutableState.value = WipeState.Idle
    }

    private suspend fun runSteps(): Boolean {
        val failed = eraser.erase { mutableState.value = WipeState.Erasing(it) }
        resting = if (failed == null) WipeState.Idle else WipeState.Failed(failed)
        mutableState.value = resting
        return failed == null
    }

    companion object {
        const val TICK_MILLIS: Long = 50L
        private const val SECOND_MILLIS: Long = 1_000L

        /** Two frames at 60 Hz: iOS and Android hand out touches with a frame. */
        internal const val SETTLE_MILLIS: Long = 34L
        internal const val SETTLE_ROUNDS: Int = 5
    }
}
