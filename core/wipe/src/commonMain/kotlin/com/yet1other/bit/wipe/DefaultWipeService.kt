package com.yet1other.bit.wipe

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
 * The emergency wipe (architecture §3.7). The hold is timed here in [TICK_MILLIS] steps, so the screen only reports
 * press and release; a completed hold starts the erase in [scope], which a closed screen cannot cancel. Once the erase
 * has started there is no way back: a release is ignored.
 *
 * After a wipe that finished, [afterWipe] takes the app to C1 with no sign of a wipe (a restart, or a new graph), and
 * the state goes back to [WipeState.Idle]. [resumeIfMarked] runs the same steps at launch, before the app opens the
 * vault or the database, when a wipe did not finish (a crash, a kill, a failed step).
 *
 * Call [holdStarted] and [holdReleased] from the main thread; [scope] runs the hold and the erase.
 */
class DefaultWipeService(
    private val marker: WipeMarker,
    steps: WipeSteps,
    private val scope: CoroutineScope,
    private val afterWipe: () -> Unit,
) : WipeService {

    private val eraser = WipeEraser(marker, steps)
    private val mutableState = MutableStateFlow<WipeState>(WipeState.Idle)
    private var hold: Job? = null

    /** What a release goes back to: the failed screen after a failed wipe, "Erase everything?" otherwise. */
    private var resting: WipeState = WipeState.Idle

    override val state: StateFlow<WipeState> = mutableState.asStateFlow()

    override fun holdStarted() {
        when (mutableState.value) {
            WipeState.Idle, is WipeState.Failed -> Unit
            is WipeState.Holding, is WipeState.Erasing, WipeState.Done -> return
        }
        mutableState.value = WipeState.Holding(0f)
        hold = scope.launch {
            for (tick in 1..TICKS) {
                delay(TICK_MILLIS)
                mutableState.value = WipeState.Holding(tick.toFloat() / TICKS)
            }
            hold = null
            erase()
        }
    }

    override fun holdReleased() {
        if (mutableState.value !is WipeState.Holding) return
        hold?.cancel()
        hold = null
        mutableState.value = resting
    }

    /**
     * At launch, before the vault or the database opens: true when an unfinished wipe was found and has now finished,
     * so the app starts with nothing (C1). When a step fails again, the state stays [WipeState.Failed] and the app
     * shows the wipe screen so the user can hold again.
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
        const val TICKS: Int = (WipeService.HOLD_MILLIS / TICK_MILLIS).toInt()
    }
}
