package com.yet1other.bit.ui.screens.verify

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.action_open_settings_android
import com.yet1other.bit.resources.action_open_settings_ios
import com.yet1other.bit.resources.profile_verify_camera_failed
import com.yet1other.bit.ui.common.CameraPermission
import com.yet1other.bit.ui.common.QrScanner
import com.yet1other.bit.ui.common.isApplePlatform
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/* The camera of a step that scans: on the verify page and in the New message sheet. */

/**
 * Asks once in the life of the page, and once more when the system took the answer back ("Only this time") and the page
 * came back in a new process; else it only looks, each time the app comes to the front.
 */
@Composable
internal fun CameraStateEffect(
    camera: CameraPermission,
    scanning: Boolean,
    onChanged: (CameraPermission.State) -> Unit,
) {
    if (LocalInspectionMode.current) return
    val scope = rememberCoroutineScope()
    var asked by rememberSaveable { mutableStateOf(false) }
    // Before the look below, which then knows that the question is up.
    LaunchedEffect(camera, scanning) {
        if (scanning && (!asked || camera.current() == CameraPermission.State.NotAsked)) {
            asked = true
            onChanged(camera.request())
        }
    }
    LifecycleResumeEffect(camera) {
        val look = scope.launch { onChanged(camera.current()) }
        onPauseOrDispose { look.cancel() }
    }
}

/** The camera with the scan brackets, dark until it is [on], and [hint] under it. */
@Composable
internal fun CameraPicture(on: Boolean, label: String, hint: String, onText: (String) -> Unit, onFailed: () -> Unit) {
    CameraFrame(label) {
        if (on && !LocalInspectionMode.current) QrScanner(onText, onFailed, Modifier.fillMaxSize().keepScreenOn())
    }
    Text(
        text = hint,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Refused: why the camera is needed, and the way to the system settings. */
@Composable
internal fun CameraRefused(body: String, onOpenSettings: () -> Unit) =
    CameraOff(
        title = stringResource(Res.string.profile_verify_camera_off_title),
        body = body,
        action =
            stringResource(
                if (isApplePlatform) Res.string.action_open_settings_ios else Res.string.action_open_settings_android,
            ),
        onAction = onOpenSettings,
    )

/** Allowed, but another app has it, or it is broken. */
@Composable
internal fun CameraFailed(onTryAgain: () -> Unit) =
    CameraOff(
        title = stringResource(Res.string.profile_verify_camera_failed),
        body = null,
        action = stringResource(Res.string.profile_verify_try_again),
        onAction = onTryAgain,
    )

/** 326 dp dark area, extra-large corners, four 40 dp primary-fixed brackets (4 dp, medium outer corner) 63 dp in. */
@Composable
private fun CameraFrame(label: String, picture: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val bracketColor = colors.primaryFixed
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .height(326.dp)
                .clip(RoundedCornerShape(AppTokens.Corner.extraLarge))
                .background(colors.scrim)
                .drawWithContent {
                    drawContent()
                    val inset = 63.dp.toPx()
                    val arm = 40.dp.toPx()
                    val stroke = 4.dp.toPx()
                    val radius = AppTokens.Corner.medium.toPx()
                    val big = Size(arm * 2, arm * 2)
                    val left = inset
                    val top = inset
                    val right = size.width - inset
                    val bottom = size.height - inset
                    fun bracket(clipLeft: Float, clipTop: Float, rectLeft: Float, rectTop: Float) {
                        clipRect(clipLeft, clipTop, clipLeft + arm, clipTop + arm) {
                            drawRoundRect(
                                color = bracketColor,
                                topLeft = Offset(rectLeft + stroke / 2, rectTop + stroke / 2),
                                size = Size(big.width - stroke, big.height - stroke),
                                cornerRadius = CornerRadius(radius, radius),
                                style = Stroke(width = stroke),
                            )
                        }
                    }
                    bracket(left, top, left, top)
                    bracket(right - arm, top, right - big.width, top)
                    bracket(left, bottom - arm, left, bottom - big.height)
                    bracket(right - arm, bottom - arm, right - big.width, bottom - big.height)
                }
                .clearAndSetSemantics {
                    contentDescription = label
                    role = Role.Image
                },
    ) {
        picture()
    }
}

/** No picture: no_photography, why and what to do about it, in the camera's place. No button without an [action]. */
@Composable
internal fun CameraOff(title: String, body: String?, action: String?, onAction: () -> Unit) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 326.dp)
                .background(
                    MaterialTheme.colorScheme.surfaceContainerHighest,
                    RoundedCornerShape(AppTokens.Corner.extraLarge),
                )
                .padding(24.dp)
                .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_no_photography),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.iconLarge),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        if (body != null) {
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (action != null) {
            FilledTonalButton(onClick = onAction, shapes = buttonShapes(ButtonDefaults.MinHeight)) {
                Text(action, textAlign = TextAlign.Center)
            }
        }
    }
}
