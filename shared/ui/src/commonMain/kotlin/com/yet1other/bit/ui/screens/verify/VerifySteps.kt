package com.yet1other.bit.ui.screens.verify

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.verify.PersonToVerify
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_info
import com.yet1other.bit.ui.common.AppLoadingIndicator
import com.yet1other.bit.ui.common.rememberAppMotion
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/* What follows a scan: waiting for the other person, and how it ended. On the verify page and in the New message sheet. */

/** The peer, "Show this code to Sam:", the check code, then the loading indicator and "Waiting for Sam to confirm…". */
@Composable
internal fun ColumnScope.WaitingStep(peer: PersonToVerify, checkCode: List<String>?, name: String) {
    VerifyPeerRow(peer, Modifier.fillMaxWidth().padding(top = 16.dp))
    Text(
        text = stringResource(Res.string.profile_verify_show_code, name),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    CheckCodeBox(checkCode, Modifier.align(Alignment.CenterHorizontally).keepScreenOn())
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppLoadingIndicator(Modifier.size(32.dp).clearAndSetSemantics { })
        Text(
            text = stringResource(Res.string.profile_verify_waiting, name),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

/** How a result looks: what went well, what may be somebody else's phone, and what only did not work. */
internal enum class ResultTone(val icon: DrawableResource) {
    Good(Res.drawable.ic_verified),
    Danger(Res.drawable.ic_gpp_bad),
    Failed(Res.drawable.ic_info),
}

/**
 * The result: a 64 dp circle (verified on primary-container, gpp_bad or error on error-container, info on a neutral one), the title as a
 * heading and the body, announced politely. A confirm haptic on success, a reject haptic otherwise, once for
 * each [result].
 */
@Composable
internal fun VerifyResultText(result: Any, tone: ResultTone, title: String, body: String, icon: DrawableResource = tone.icon) {
    val colors = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(result) {
        haptics.performHapticFeedback(if (tone == ResultTone.Good) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
    }
    val [container, content] = when (tone) {
        ResultTone.Good -> colors.primaryContainer to colors.onPrimaryContainer
        ResultTone.Danger -> colors.errorContainer to colors.onErrorContainer
        ResultTone.Failed -> colors.surfaceContainerHighest to colors.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .padding(top = 48.dp)
            .size(64.dp)
            .clip(CircleShape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(AppTokens.Size.iconLarge),
        )
    }
    Column(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
        Text(body, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
    }
}

/** A button of a step, full width, 56 dp: the [main] one filled, the others outlined. */
@Composable
internal fun VerifyButton(label: String, main: Boolean, onClick: () -> Unit) {
    val height = ButtonDefaults.MediumContainerHeight
    val shapes = buttonShapes(height)
    val modifier = Modifier.fillMaxWidth().heightIn(min = height)
    val padding = ButtonDefaults.contentPaddingFor(height)
    val text = @Composable { Text(label, style = ButtonDefaults.textStyleFor(height), textAlign = TextAlign.Center) }
    if (main) {
        Button(onClick, shapes, modifier, contentPadding = padding) { text() }
    } else {
        OutlinedButton(onClick, shapes, modifier, contentPadding = padding) { text() }
    }
}

/** Button shapes for [height] with the press morph; none under reduce motion. */
@Composable
internal fun buttonShapes(height: Dp): ButtonShapes {
    val shapes = ButtonDefaults.shapesFor(height)
    return if (rememberAppMotion().reduceMotion) ButtonShapes(shapes.shape, shapes.shape) else shapes
}
