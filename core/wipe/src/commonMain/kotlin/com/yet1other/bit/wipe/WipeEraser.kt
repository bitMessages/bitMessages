package com.yet1other.bit.wipe

import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.wipe.WipeStep
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * The steps of §6.6 in their order. Whoever wipes may have to hand over the phone in the next minute, so a step that
 * fails does not save what comes after it: every other step still runs. Only the marker comes before everything:
 * without it nothing is erased, since nobody would finish a wipe that is killed. It goes last, and only when nothing
 * failed, so the next try runs every step again.
 */
internal class WipeEraser(private val marker: WipeMarker, private val steps: WipeSteps) {

    /**
     * Null when every step finished, otherwise the first step that failed. [onStep] is told each step before it runs.
     */
    suspend fun erase(onStep: (WipeStep) -> Unit = {}): WipeStep? {
        var failed: WipeStep? = null
        for (step in WipeStep.entries) {
            if (step == WipeStep.Finish && failed != null) break
            onStep(step)
            if (finishes(step)) continue
            failed = failed ?: step
            if (step == WipeStep.Marker) break
        }
        return failed
    }

    private suspend fun finishes(step: WipeStep): Boolean =
        try {
            run(step)
            true
        } catch (e: Throwable) {
            // The end of the wipe's own coroutine, and only that. A sealed database and a time limit throw a
            // cancellation
            // too, and an Error (no memory, a library that does not load) would come back at every launch and keep the
            // rest
            // for ever.
            currentCoroutineContext().ensureActive()
            // The step's name only: wipe_failures{step} (architecture §9). Never what it was erasing.
            Log.w(TAG, "wipe step failed: ${step.name} (${e::class.simpleName})")
            false
        }

    private suspend fun run(step: WipeStep) =
        when (step) {
            WipeStep.Marker -> mark()
            WipeStep.StopRuntime -> steps.stopRuntime()
            WipeStep.Keys -> steps.eraseKeys()
            WipeStep.Database -> steps.eraseDatabase()
            WipeStep.Files -> steps.eraseFiles()
            WipeStep.SystemTraces -> steps.clearSystemTraces()
            WipeStep.Finish -> marker.delete()
        }

    /**
     * A wipe that is done again has its marker. It is written anew, but a disk that refuses that does not stop what has
     * begun. One that was not written whole is from a wipe that erased nothing yet.
     */
    private suspend fun mark() {
        if (!marker.exists()) return marker.write(earlierLeft = steps.begin())
        val earlierLeft = marker.earlierLeft()
        try {
            marker.write(earlierLeft ?: true)
        } catch (e: Exception) {
            if (earlierLeft == null) throw e
            Log.w(TAG, "the marker is there and was not written again (${e::class.simpleName})")
        }
    }

    private companion object {
        const val TAG = "Wipe"
    }
}
