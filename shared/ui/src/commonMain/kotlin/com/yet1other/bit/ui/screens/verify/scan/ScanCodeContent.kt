package com.yet1other.bit.ui.screens.verify.scan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.verify.scan.PreviewScanCodeComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Camera
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.ScanResult
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Step
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_cancel
import com.yet1other.bit.resources.groups_back_to_message
import com.yet1other.bit.resources.home_new_scan
import com.yet1other.bit.resources.profile_verify_any_blocked_body
import com.yet1other.bit.resources.profile_verify_any_camera
import com.yet1other.bit.resources.profile_verify_any_camera_off_body
import com.yet1other.bit.resources.profile_verify_any_checking
import com.yet1other.bit.resources.profile_verify_any_no_answer_body
import com.yet1other.bit.resources.profile_verify_any_no_camera_body
import com.yet1other.bit.resources.profile_verify_any_no_camera_title
import com.yet1other.bit.resources.profile_verify_any_not_a_code_body
import com.yet1other.bit.resources.profile_verify_any_not_near_body
import com.yet1other.bit.resources.profile_verify_any_not_stored_body
import com.yet1other.bit.resources.profile_verify_any_point
import com.yet1other.bit.resources.profile_verify_any_too_old_body
import com.yet1other.bit.resources.profile_verify_any_yours_body
import com.yet1other.bit.resources.profile_verify_blocked_title
import com.yet1other.bit.resources.profile_verify_done
import com.yet1other.bit.resources.profile_verify_each_other_body
import com.yet1other.bit.resources.profile_verify_each_other_title
import com.yet1other.bit.resources.profile_verify_no_answer_body
import com.yet1other.bit.resources.profile_verify_no_answer_title
import com.yet1other.bit.resources.profile_verify_not_a_code_title
import com.yet1other.bit.resources.profile_verify_not_near_title
import com.yet1other.bit.resources.profile_verify_not_stored_body
import com.yet1other.bit.resources.profile_verify_not_stored_title
import com.yet1other.bit.resources.profile_verify_not_verified
import com.yet1other.bit.resources.profile_verify_they_saw_body
import com.yet1other.bit.resources.profile_verify_too_old_title
import com.yet1other.bit.resources.profile_verify_try_again
import com.yet1other.bit.resources.profile_verify_yours_title
import com.yet1other.bit.ui.common.AppLoadingIndicator
import com.yet1other.bit.ui.common.CameraPermission
import com.yet1other.bit.ui.common.SheetHead
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.common.rememberCameraPermission
import com.yet1other.bit.ui.screens.groups.GroupSheetPreview
import com.yet1other.bit.ui.screens.verify.CameraFailed
import com.yet1other.bit.ui.screens.verify.CameraOff
import com.yet1other.bit.ui.screens.verify.CameraPicture
import com.yet1other.bit.ui.screens.verify.CameraRefused
import com.yet1other.bit.ui.screens.verify.CameraStateEffect
import com.yet1other.bit.ui.screens.verify.ResultTone
import com.yet1other.bit.ui.screens.verify.VerifyButton
import com.yet1other.bit.ui.screens.verify.VerifyResultText
import com.yet1other.bit.ui.screens.verify.WaitingStep
import org.jetbrains.compose.resources.stringResource

/**
 * "Scan QR code" in the New message sheet: the camera, the check code while the other person looks at it, or how it
 * ended, with the buttons at the bottom. The parts are those of the verify page. It fills its sheet.
 */
@Composable
internal fun ScanCodeContent(component: ScanCodeComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val camera = rememberCameraPermission()
    CameraStateEffect(camera, scanning = model.step is Step.Scan) { state ->
        state.toCamera()?.let(component::onCameraChanged)
    }
    val title = stringResource(Res.string.home_new_scan)
    val name = model.peer?.let { peerNameText(it.name) }
    Column(modifier.fillMaxSize().semantics { paneTitle = title }) {
        SheetHead(title, stringResource(Res.string.groups_back_to_message), component::onBackClicked, back = true)
        Column(
            modifier =
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (val step = model.step) {
                is Step.Scan -> CameraStep(step.camera, component, camera::openSettings)
                is Step.Waiting -> {
                    val peer = model.peer
                    if (peer == null || name == null) Checking() else WaitingStep(peer, step.checkCode, name)
                }
                is Step.Result -> {
                    val [text, body] = resultText(step.result, name)
                    VerifyResultText(step.result, step.result.tone, text, body)
                }
            }
        }
        Buttons(model.step, component)
    }
}

internal fun CameraPermission.State.toCamera(): Camera? =
    when (this) {
        CameraPermission.State.NotAsked -> null
        CameraPermission.State.Allowed -> Camera.Allowed
        CameraPermission.State.Refused -> Camera.Refused
        CameraPermission.State.Missing -> Camera.Missing
    }

@Composable
private fun CameraStep(camera: Camera, component: ScanCodeComponent, onOpenSettings: () -> Unit) =
    when (camera) {
        Camera.Refused -> CameraRefused(stringResource(Res.string.profile_verify_any_camera_off_body), onOpenSettings)
        Camera.Failed -> CameraFailed(onTryAgain = { component.onCameraChanged(Camera.Allowed) })
        Camera.Missing ->
            CameraOff(
                title = stringResource(Res.string.profile_verify_any_no_camera_title),
                body = stringResource(Res.string.profile_verify_any_no_camera_body),
                action = null,
                onAction = {},
            )
        Camera.Asking,
        Camera.Allowed ->
            CameraPicture(
                on = camera == Camera.Allowed,
                label = stringResource(Res.string.profile_verify_any_camera),
                hint = stringResource(Res.string.profile_verify_any_point),
                onText = component::onCodeScanned,
                onFailed = { component.onCameraChanged(Camera.Failed) },
            )
    }

/** A code was read, and it is not known yet whose it is. */
@Composable
internal fun Checking() {
    Row(
        modifier =
            Modifier.fillMaxWidth().padding(top = 48.dp).semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppLoadingIndicator(Modifier.size(32.dp).clearAndSetSemantics {})
        Text(
            text = stringResource(Res.string.profile_verify_any_checking),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun ColumnScope.Buttons(step: Step, component: ScanCodeComponent) {
    if (step is Step.Scan) return
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (step == Step.Result(ScanResult.Verified)) {
            VerifyButton(
                stringResource(Res.string.profile_verify_done),
                main = true,
                onClick = component::onBackClicked,
            )
        } else {
            if (step is Step.Result)
                VerifyButton(
                    stringResource(Res.string.profile_verify_try_again),
                    main = true,
                    onClick = component::onTryAgainClicked,
                )
            VerifyButton(stringResource(Res.string.common_cancel), main = false, onClick = component::onBackClicked)
        }
    }
}

internal val ScanResult.tone: ResultTone
    get() =
        when (this) {
            ScanResult.Verified -> ResultTone.Good
            ScanResult.TheySawDifferentCode -> ResultTone.Danger
            ScanResult.NotACode,
            ScanResult.Yours,
            ScanResult.NotNear,
            ScanResult.TooOld,
            ScanResult.NoAnswer,
            ScanResult.NotStored,
            ScanResult.Blocked -> ResultTone.Failed
        }

/** What happened, and the next step. [name]: of the person, once it is known whose code it was. */
@Composable
internal fun resultText(result: ScanResult, name: String?): Pair<String, String> =
    when (result) {
        ScanResult.Verified ->
            stringResource(Res.string.profile_verify_each_other_title, name.orEmpty()) to
                stringResource(Res.string.profile_verify_each_other_body, name.orEmpty())
        ScanResult.TheySawDifferentCode ->
            stringResource(Res.string.profile_verify_not_verified) to
                stringResource(Res.string.profile_verify_they_saw_body, name.orEmpty())
        ScanResult.NotACode ->
            stringResource(Res.string.profile_verify_not_a_code_title) to
                stringResource(Res.string.profile_verify_any_not_a_code_body)
        ScanResult.Yours ->
            stringResource(Res.string.profile_verify_yours_title) to
                stringResource(Res.string.profile_verify_any_yours_body)
        ScanResult.NotNear ->
            stringResource(Res.string.profile_verify_not_near_title) to
                stringResource(Res.string.profile_verify_any_not_near_body)
        ScanResult.TooOld ->
            stringResource(Res.string.profile_verify_too_old_title) to
                stringResource(Res.string.profile_verify_any_too_old_body)
        ScanResult.NoAnswer ->
            stringResource(Res.string.profile_verify_no_answer_title) to
                (name?.let { stringResource(Res.string.profile_verify_no_answer_body, it) }
                    ?: stringResource(Res.string.profile_verify_any_no_answer_body))
        ScanResult.NotStored ->
            stringResource(Res.string.profile_verify_not_stored_title) to
                (name?.let { stringResource(Res.string.profile_verify_not_stored_body, it) }
                    ?: stringResource(Res.string.profile_verify_any_not_stored_body))
        ScanResult.Blocked ->
            stringResource(Res.string.profile_verify_blocked_title) to
                stringResource(Res.string.profile_verify_any_blocked_body)
    }

@Composable
private fun ScanPreview(step: Step, known: Boolean = false, dark: Boolean = false) =
    GroupSheetPreview(dark) { ScanCodeContent(PreviewScanCodeComponent(step, known)) }

@Preview @Composable private fun ScanCodePreview() = ScanPreview(Step.Scan(Camera.Allowed))

@Preview @Composable private fun ScanCodeRefusedDarkPreview() = ScanPreview(Step.Scan(Camera.Refused), dark = true)

@Preview @Composable private fun ScanCodeFailedPreview() = ScanPreview(Step.Scan(Camera.Failed))

@Preview @Composable private fun ScanCodeNoCameraPreview() = ScanPreview(Step.Scan(Camera.Missing))

@Preview @Composable private fun ScanCodeCheckingPreview() = ScanPreview(Step.Waiting(null))

@Preview @Composable private fun ScanCodeWaitingPreview() = ScanPreview(PreviewScanCodeComponent.WAITING, known = true)

@Preview(fontScale = 2f)
@Composable
private fun ScanCodeWaitingLargeTextPreview() = ScanPreview(PreviewScanCodeComponent.WAITING, known = true)

@Preview
@Composable
private fun ScanCodeDifferentDarkPreview() =
    ScanPreview(Step.Result(ScanResult.TheySawDifferentCode), known = true, dark = true)

@Preview @Composable private fun ScanCodeBlockedPreview() = ScanPreview(Step.Result(ScanResult.Blocked))

@Preview @Composable private fun ScanCodeNotACodePreview() = ScanPreview(Step.Result(ScanResult.NotACode))
