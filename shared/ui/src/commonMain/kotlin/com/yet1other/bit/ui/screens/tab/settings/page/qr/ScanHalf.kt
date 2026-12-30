package com.yet1other.bit.ui.screens.tab.settings.page.qr

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.verify.PersonToVerify
import com.yet1other.bit.feature.verify.scan.PreviewScanCodeComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Camera
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.ScanResult
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Step
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.LocalReduceMotion
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.action_open_settings_android
import com.yet1other.bit.resources.action_open_settings_ios
import com.yet1other.bit.resources.common_cancel
import com.yet1other.bit.resources.ic_no_photography
import com.yet1other.bit.resources.ic_verified
import com.yet1other.bit.resources.profile_action_message
import com.yet1other.bit.resources.profile_verify_any_camera
import com.yet1other.bit.resources.profile_verify_any_camera_off_body
import com.yet1other.bit.resources.profile_verify_any_no_camera_title
import com.yet1other.bit.resources.profile_verify_camera_failed
import com.yet1other.bit.resources.profile_verify_camera_off_title
import com.yet1other.bit.resources.profile_verify_try_again
import com.yet1other.bit.resources.settings_qr_camera_busy
import com.yet1other.bit.resources.settings_qr_no_camera_body
import com.yet1other.bit.resources.settings_qr_scan_another
import com.yet1other.bit.resources.settings_qr_scan_point
import com.yet1other.bit.resources.settings_qr_scan_title
import com.yet1other.bit.resources.settings_qr_verified
import com.yet1other.bit.resources.settings_qr_verified_body
import com.yet1other.bit.ui.common.AvatarBadge
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.GroupedListDefaults
import com.yet1other.bit.ui.common.LightSystemBarIcons
import com.yet1other.bit.ui.common.NotSavedSnackbar
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.QrScanner
import com.yet1other.bit.ui.common.isApplePlatform
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.common.rememberCameraPermission
import com.yet1other.bit.ui.screens.chat.component.OverPhotoColors
import com.yet1other.bit.ui.screens.tab.settings.component.settingsButtonShapes
import com.yet1other.bit.ui.screens.verify.CameraStateEffect
import com.yet1other.bit.ui.screens.verify.VerifyButton
import com.yet1other.bit.ui.screens.verify.VerifyResultText
import com.yet1other.bit.ui.screens.verify.WaitingStep
import com.yet1other.bit.ui.screens.verify.mono
import com.yet1other.bit.ui.screens.verify.scan.Checking
import com.yet1other.bit.ui.screens.verify.scan.resultText
import com.yet1other.bit.ui.screens.verify.scan.toCamera
import com.yet1other.bit.ui.screens.verify.scan.tone
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * Scan (Qr7 board): the camera over the whole page, dark in both themes, with the frame for the code. Without a picture
 * (no permission, no camera) and once a code was read it is a page as the others: the check code while the other person
 * looks at it, then how it ended.
 */
@Composable
internal fun ScanHalf(component: ScanCodeComponent, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val camera = rememberCameraPermission()
    CameraStateEffect(camera, scanning = model.step is Step.Scan) { state ->
        state.toCamera()?.let(component::onCameraChanged)
    }
    val title = stringResource(Res.string.settings_qr_scan_title)
    val step = model.step

    Box(modifier.fillMaxSize().semantics { paneTitle = title }) {
        if (step is Step.Scan && (step.camera == Camera.Allowed || step.camera == Camera.Asking)) {
            LightSystemBarIcons()
            AppTheme(darkTheme = true, reduceMotion = LocalReduceMotion.current) {
                CameraView(
                    on = step.camera == Camera.Allowed,
                    onText = component::onCodeScanned,
                    onFailed = { component.onCameraChanged(Camera.Failed) },
                )
                CompositionLocalProvider(LocalContentColor provides OverPhotoColors.content) { QrTopBar(title, onBack) }
            }
        } else {
            Surface(
                Modifier.fillMaxSize(),
                color = GroupedListDefaults.pageColor,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Column {
                    QrTopBar(title, onBack)
                    Column(
                        modifier =
                            Modifier.fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(
                                        WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                                    ),
                                )
                                .padding(
                                    start = 24.dp,
                                    end = 24.dp,
                                    top = 8.dp,
                                    bottom = if (step is Step.Scan) HalvesPillRoom else 16.dp,
                                ),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        when (step) {
                            is Step.Scan ->
                                NoPicture(step.camera, camera::openSettings) {
                                    component.onCameraChanged(Camera.Allowed)
                                }
                            is Step.Waiting -> {
                                val peer = model.peer
                                if (peer == null) Checking()
                                else WaitingStep(peer, step.checkCode, peerNameText(peer.name))
                                VerifyButton(
                                    stringResource(Res.string.common_cancel),
                                    main = false,
                                    onClick = component::onBackClicked,
                                )
                            }
                            is Step.Result -> Result(step.result, model.peer, component)
                        }
                    }
                }
            }
        }
        NotSavedSnackbar(
            component.notSaved,
            Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                )
                .padding(16.dp),
        )
    }
}

/**
 * The picture is darker around the frame, which stands a little over the middle. In a low window there is no room for
 * the hint under it.
 */
@Composable
private fun CameraView(on: Boolean, onText: (String) -> Unit, onFailed: () -> Unit) {
    val label = stringResource(Res.string.profile_verify_any_camera)
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim)) {
        if (on && !LocalInspectionMode.current) QrScanner(onText, onFailed, Modifier.fillMaxSize().keepScreenOn())
        val insets = WindowInsets.safeDrawing.asPaddingValues()
        val above = insets.calculateTopPadding() + QrTopBarRoom + 16.dp
        val below = insets.calculateBottomPadding() + HalvesPillRoom
        val side = minOf(FrameSide, maxWidth - 64.dp, maxHeight - above - below).coerceAtLeast(120.dp)
        val top = (maxHeight * FRAME_MIDDLE - side / 2).coerceIn(above, maxOf(above, maxHeight - below - side))
        Frame(Modifier.padding(top = top).align(Alignment.TopCenter).size(side), label)
        if (maxHeight - below - top - side >= HintRoom) {
            Text(
                text = stringResource(Res.string.settings_qr_scan_point),
                style = MaterialTheme.typography.bodyLarge,
                color = OverPhotoColors.content,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(start = 32.dp, end = 32.dp, top = top + side + 28.dp)
                        .clearAndSetSemantics {},
            )
        }
    }
}

private val FrameSide = 280.dp
private const val FRAME_MIDDLE = 0.42f
private val HintRoom = 72.dp

/** Four round corners of 6 dp, and what is outside of them darker. */
@Composable
private fun Frame(modifier: Modifier, label: String) {
    val hint = stringResource(Res.string.settings_qr_scan_point)
    Spacer(
        modifier
            .drawWithCache {
                val corner = 40.dp.toPx()
                val arm = 32.dp.toPx()
                val line = 6.dp.toPx()
                val far = 4_000.dp.toPx()
                val around =
                    Path().apply {
                        fillType = PathFillType.EvenOdd
                        addRect(Rect(-far, -far, size.width + far, size.height + far))
                        addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(corner)))
                    }
                // One corner, at the top left; the others are the same turned.
                val bracket =
                    Path().apply {
                        val edge = line / 2
                        moveTo(edge, corner + arm)
                        lineTo(edge, corner)
                        arcTo(
                            Rect(edge, edge, 2 * corner - edge, 2 * corner - edge),
                            startAngleDegrees = 180f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false,
                        )
                        lineTo(corner + arm, edge)
                    }
                onDrawBehind {
                    drawPath(around, Color.Black.copy(alpha = 0.45f))
                    repeat(4) { turn ->
                        rotate(90f * turn) {
                            drawPath(bracket, OverPhotoColors.content, style = Stroke(line, cap = StrokeCap.Round))
                        }
                    }
                }
            }
            .clearAndSetSemantics {
                contentDescription = "$label $hint"
                role = Role.Image
            },
    )
}

/** Why there is no picture, and what to do about it. */
@Composable
private fun NoPicture(camera: Camera, onOpenSettings: () -> Unit, onTryAgain: () -> Unit) {
    val [title, body] =
        when (camera) {
            Camera.Missing -> Res.string.profile_verify_any_no_camera_title to Res.string.settings_qr_no_camera_body
            Camera.Failed -> Res.string.profile_verify_camera_failed to Res.string.settings_qr_camera_busy
            else -> Res.string.profile_verify_camera_off_title to Res.string.profile_verify_any_camera_off_body
        }
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier =
                Modifier.size(AvatarSize.Hero)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(Res.drawable.ic_no_photography),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp),
            )
        }
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        val action =
            when (camera) {
                Camera.Failed -> Res.string.profile_verify_try_again
                Camera.Missing -> null
                else ->
                    if (isApplePlatform) Res.string.action_open_settings_ios
                    else Res.string.action_open_settings_android
            }
        if (action != null) {
            Button(
                onClick = if (camera == Camera.Failed) onTryAgain else onOpenSettings,
                shapes = settingsButtonShapes(),
                modifier = Modifier.padding(top = 12.dp),
            ) {
                Text(stringResource(action), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun ColumnScope.Result(result: ScanResult, peer: PersonToVerify?, component: ScanCodeComponent) {
    if (result == ScanResult.Verified && peer != null) {
        Verified(peer)
        VerifyButton(
            stringResource(Res.string.profile_action_message),
            main = true,
            onClick = component::onMessageClicked,
        )
        VerifyButton(
            stringResource(Res.string.settings_qr_scan_another),
            main = false,
            onClick = component::onTryAgainClicked,
        )
    } else {
        val [text, body] = resultText(result, peer?.let { peerNameText(it.name) })
        VerifyResultText(result, result.tone, text, body)
        VerifyButton(
            stringResource(Res.string.profile_verify_try_again),
            main = true,
            onClick = component::onTryAgainClicked,
        )
    }
}

/** The person with the badge, once with a haptic. */
@Composable
private fun Verified(peer: PersonToVerify) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(peer) { haptics.performHapticFeedback(HapticFeedbackType.Confirm) }
    val colors = MaterialTheme.colorScheme
    Column(
        modifier =
            Modifier.fillMaxWidth().padding(top = 48.dp, bottom = 16.dp).semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PeerAvatar(peer.avatar, peer.initial, colorIndex = null, size = 80.dp) {
            AvatarBadge(
                icon = painterResource(Res.drawable.ic_verified),
                size = 32.dp,
                iconSize = 20.dp,
                ringColor = GroupedListDefaults.pageColor,
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
            )
        }
        Text(
            text = stringResource(Res.string.settings_qr_verified, peerNameText(peer.name)),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp).semantics { heading() },
        )
        Text("#${peer.name.code}", style = MaterialTheme.typography.bodyMedium.mono())
        Text(
            text = stringResource(Res.string.settings_qr_verified_body),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ScanHalfPreview(step: Step, known: Boolean = false, dark: Boolean = false) {
    AppTheme(darkTheme = dark) { ScanHalf(PreviewScanCodeComponent(step, known), onBack = {}) }
}

@Preview @Composable private fun ScanHalfRefusedPreview() = ScanHalfPreview(Step.Scan(Camera.Refused))

@Preview
@Composable
private fun ScanHalfWaitingPreview() = ScanHalfPreview(PreviewScanCodeComponent.WAITING, known = true)

@Preview
@Composable
private fun ScanHalfVerifiedPreview() = ScanHalfPreview(Step.Result(ScanResult.Verified), known = true)

@Preview
@Composable
private fun ScanHalfDifferentDarkPreview() =
    ScanHalfPreview(Step.Result(ScanResult.TheySawDifferentCode), known = true, dark = true)
