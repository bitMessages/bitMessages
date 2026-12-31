package com.yet1other.bit.feature.verify.scan

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.verify.main.PreviewConfirmCodeComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Camera
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Output
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Step
import com.yet1other.bit.feature.verify.toVerify
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * For Compose previews and UI tests: one [step], with Sam once it is known who that is. A UI test cannot show
 * [Camera.Allowed].
 */
class PreviewScanCodeComponent(
    step: Step = Step.Scan(Camera.Asking),
    known: Boolean = false,
    private val onOutput: (Output) -> Unit = {},
) : ScanCodeComponent {

    private val state =
        MutableValue(ScanCodeComponent.Model(PreviewConfirmCodeComponent.SAM.toVerify().takeIf { known }, step))
    override val model: Value<ScanCodeComponent.Model> = state
    override val notSaved: Flow<Unit> = emptyFlow()

    override fun onBackClicked() = onOutput(Output.Back)

    override fun onCodeScanned(text: String) = Unit

    /** The camera of a preview is what [step] says. */
    override fun onCameraChanged(camera: Camera) = Unit

    override fun onTryAgainClicked() {
        state.value = ScanCodeComponent.Model(peer = null, step = Step.Scan(Camera.Asking))
    }

    override fun onMessageClicked() = Unit

    companion object {
        val WAITING = Step.Waiting(listOf("A7F3", "09C2"))
    }
}
