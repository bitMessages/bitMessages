package com.yet1other.bit.feature.pairing

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.pairing.PairingComponent.Output
import com.yet1other.bit.feature.pairing.PairingComponent.Step

/**
 * For Compose previews and UI tests: pairing with Sam. [state] picks a Pairing-states frame and [method] the platform
 * row (iOS system sheet, Android shows the PIN, Android enters the PIN). Pair moves through the steps; on the PIN-entry
 * path, a full PIN ending in 0 fails, so both endings can be tried.
 */
class PreviewPairingComponent(
    state: State = State.Ask,
    private val method: Method = Method.SystemSheet,
    private val onOutput: (Output) -> Unit = {},
) : PairingComponent {

    /** The drawn frames (Pairing.dc.html `state`). */
    enum class State {
        Ask,
        Pin,
        Waiting,
        Success,
        Failure,
    }

    /** How this phone handles the PIN: the iOS system sheet, or the app's Android PIN UI. */
    enum class Method {
        SystemSheet,
        ShowPin,
        EnterPin,
    }

    private val current =
        MutableValue(
            PairingComponent.Model(
                peerName = "Sam",
                step =
                    when (state) {
                        State.Ask -> Step.Ask
                        State.Pin -> pinStep()
                        State.Waiting -> Step.Waiting
                        State.Success -> Step.Success
                        State.Failure -> Step.Failure
                    },
            ),
        )
    override val model: Value<PairingComponent.Model> = current

    override fun onPairClicked() {
        when (val step = current.value.step) {
            Step.Ask -> moveTo(pinStep())
            is Step.EnterPin -> if (step.canPair) moveTo(if (step.pin.endsWith('0')) Step.Failure else Step.Success)
            else -> Unit
        }
    }

    override fun onPinChanged(pin: String) {
        if (current.value.step !is Step.EnterPin) return
        val digits = pin.filter { it in '0'..'9' }.take(PIN_LENGTH)
        moveTo(Step.EnterPin(digits, canPair = digits.length == PIN_LENGTH))
    }

    override fun onCancelClicked() = onOutput(Output.Dismissed)

    override fun onDoneClicked() = onOutput(Output.Paired)

    override fun onTryAgainClicked() = moveTo(pinStep())

    private fun pinStep(): Step =
        when (method) {
            Method.SystemSheet -> Step.SystemSheet
            Method.ShowPin -> Step.ShowPin(PIN)
            Method.EnterPin -> Step.EnterPin("4829", canPair = false)
        }

    private fun moveTo(step: Step) {
        current.value = current.value.copy(step = step)
    }

    private companion object {
        const val PIN_LENGTH = 6

        /** The drawn PIN, shown "482 913". */
        const val PIN = "482913"
    }
}
