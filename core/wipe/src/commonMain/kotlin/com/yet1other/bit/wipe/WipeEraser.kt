package com.yet1other.bit.wipe

import com.yet1other.bit.common.Log
import com.yet1other.bit.domain.wipe.WipeStep
import kotlinx.coroutines.CancellationException

/** The steps of §6.6 in their order. [onStep] is told each step before it runs. */
internal class WipeEraser(private val marker: WipeMarker, private val steps: WipeSteps) {

    /** Null when every step finished, otherwise the step that failed. Nothing after a failed step runs. */
    suspend fun erase(onStep: (WipeStep) -> Unit = {}): WipeStep? {
        for (step in WipeStep.entries) {
            onStep(step)
            try {
                run(step)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The step's name only: wipe_failures{step} (architecture §9). Never what it was erasing.
                Log.w(TAG, "wipe step failed: ${step.name} (${e::class.simpleName})")
                return step
            }
        }
        return null
    }

    private suspend fun run(step: WipeStep) = when (step) {
        WipeStep.Marker -> {
            if (!marker.exists()) steps.begin()
            marker.write()
        }
        WipeStep.StopRuntime -> steps.stopRuntime()
        WipeStep.Keys -> steps.eraseKeys()
        WipeStep.Database -> steps.eraseDatabase()
        WipeStep.Files -> steps.eraseFiles()
        WipeStep.SystemTraces -> steps.clearSystemTraces()
        WipeStep.Finish -> marker.delete()
    }

    private companion object {
        const val TAG = "Wipe"
    }
}
