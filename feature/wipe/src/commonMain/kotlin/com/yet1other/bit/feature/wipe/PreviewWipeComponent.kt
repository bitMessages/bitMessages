package com.yet1other.bit.feature.wipe

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.wipe.WipeComponent.Output

/**
 * For Compose previews and UI tests. [state] picks a Wipe-states frame. The hold is timed by `WipeService` in the app,
 * so here pressing shows the drawn holding frame (two thirds) and releasing goes back. [keepsSaved] draws the ready
 * frame with "Also erase Saved messages" off.
 */
class PreviewWipeComponent(
    state: State = State.Ready,
    keepsSaved: Boolean = false,
    private val onOutput: (Output) -> Unit = {},
) : WipeComponent {

    /** The drawn frames (after the wipe is C1, not this screen). */
    enum class State {
        Ready,
        Holding,
        Error,
    }

    private val resting: WipeComponent.State =
        if (state == State.Error) WipeComponent.State.Failed else WipeComponent.State.Ready

    private val current =
        MutableValue(
            WipeComponent.Model(
                state = if (state == State.Holding) HOLDING else resting,
                holdMillis = HOLD_MILLIS,
                canLeave = state != State.Error,
                keepsSaved = keepsSaved,
            ),
        )
    override val model: Value<WipeComponent.Model> = current

    override fun onHoldStarted() = moveTo(HOLDING)

    override fun onHoldReleased() = moveTo(resting)

    override fun onWindowFocusLost() = Unit

    override fun onCloseClicked() {
        if (current.value.state != WipeComponent.State.Erasing && current.value.canLeave) onOutput(Output.Close)
    }

    private fun moveTo(state: WipeComponent.State) {
        current.value = current.value.copy(state = state)
    }

    private companion object {
        const val HOLD_MILLIS = 3_000L
        val HOLDING = WipeComponent.State.Holding(progress = 0.66f)
    }
}
