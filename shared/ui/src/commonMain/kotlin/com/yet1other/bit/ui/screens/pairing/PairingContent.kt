package com.yet1other.bit.ui.screens.pairing

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.pairing.PairingComponent
import com.yet1other.bit.feature.pairing.PairingComponent.Step
import com.yet1other.bit.feature.pairing.PreviewPairingComponent
import com.yet1other.bit.feature.pairing.PreviewPairingComponent.Method
import com.yet1other.bit.feature.pairing.PreviewPairingComponent.State
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_cancel
import com.yet1other.bit.resources.ic_error
import com.yet1other.bit.resources.ic_wifi_tethering
import com.yet1other.bit.resources.pairing_ask_body
import com.yet1other.bit.resources.pairing_ask_title
import com.yet1other.bit.resources.pairing_done
import com.yet1other.bit.resources.pairing_enter_body
import com.yet1other.bit.resources.pairing_enter_title
import com.yet1other.bit.resources.pairing_failure_body
import com.yet1other.bit.resources.pairing_failure_title
import com.yet1other.bit.resources.pairing_pair
import com.yet1other.bit.resources.pairing_pair_unavailable
import com.yet1other.bit.resources.pairing_pin_description
import com.yet1other.bit.resources.pairing_pin_help
import com.yet1other.bit.resources.pairing_pin_help_description
import com.yet1other.bit.resources.pairing_pin_label
import com.yet1other.bit.resources.pairing_progress
import com.yet1other.bit.resources.pairing_show_body
import com.yet1other.bit.resources.pairing_show_title
import com.yet1other.bit.resources.pairing_success_body
import com.yet1other.bit.resources.pairing_success_title
import com.yet1other.bit.resources.pairing_try_again
import com.yet1other.bit.resources.pairing_waiting_body
import com.yet1other.bit.resources.pairing_waiting_title
import com.yet1other.bit.ui.common.AppLoadingIndicator
import com.yet1other.bit.ui.common.AppModalBottomSheet
import com.yet1other.bit.ui.common.rememberAppMotion
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * C13 fast transfer pairing (Pairing, Pairing-states): a modal bottom sheet over the screen that asked for it. Each
 * step has a 56 dp badge (wifi_tethering on primary container; the loading indicator while waiting; error on error
 * container), the title (headline-small, a heading), the body (body-large), the PIN box or the PIN field, and the
 * buttons docked at the bottom (Cancel, then the step's filled button). The steps cross-fade and the sheet resizes on
 * the theme's spatial spring; under reduce motion they fade in 100 ms and the sheet snaps.
 *
 * On iPhone the iOS system sheet shows or asks for the PIN ([Step.SystemSheet]); the app cannot restyle it, so under it
 * this sheet shows the waiting content. Drag down, back and Cancel call [PairingComponent.onCancelClicked]; after
 * success a drag down counts as Done. At the largest text sizes the content scrolls and the buttons stay.
 */
@Composable
fun PairingContent(component: PairingComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    AppModalBottomSheet(
        onDismissRequest = {
            if (model.step == Step.Success) component.onDoneClicked() else component.onCancelClicked()
        },
        modifier = modifier,
    ) {
        PairingBody(model, component)
    }
}

@Composable
private fun PairingBody(model: PairingComponent.Model, component: PairingComponent) {
    val motion = rememberAppMotion()
    Column(Modifier.fillMaxWidth()) {
        AnimatedContent(
            targetState = model.step,
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
            transitionSpec = {
                (motion.fadeEnter() togetherWith motion.fadeExit()) using
                    SizeTransform(clip = false) { _, _ -> motion.defaultSpatial() }
            },
            // The PIN field keeps its place while digits are typed: only a new step animates.
            contentKey = { it::class },
        ) { step ->
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                StepBadge(step)
                StepText(model.peerName, step)
                when (step) {
                    is Step.ShowPin -> PinBox(step.pin)
                    is Step.EnterPin ->
                        PinField(
                            peerName = model.peerName,
                            step = step,
                            onPinChanged = component::onPinChanged,
                            onPairClicked = component::onPairClicked,
                        )
                    else -> Unit
                }
            }
        }
        StepButtons(
            step = model.step,
            component = component,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 24.dp),
        )
    }
}

/** The 56 dp circle at the top: the step's icon, or the loading indicator while pairing runs. */
@Composable
private fun StepBadge(step: Step) {
    val colors = MaterialTheme.colorScheme
    val loading = step.isWaiting
    val failed = step == Step.Failure
    Box(
        modifier =
            Modifier.size(56.dp)
                .clip(CircleShape)
                .background(
                    when {
                        loading -> colors.surfaceContainerHigh
                        failed -> colors.errorContainer
                        else -> colors.primaryContainer
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            AppLoadingIndicator(
                modifier = Modifier.size(40.dp),
                contentDescription = stringResource(Res.string.pairing_progress),
            )
        } else {
            Icon(
                painter = painterResource(if (failed) Res.drawable.ic_error else Res.drawable.ic_wifi_tethering),
                contentDescription = null,
                tint = if (failed) colors.onErrorContainer else colors.onPrimaryContainer,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

/**
 * The title (a heading) and the body. Waiting and Success are read as polite live regions, Failure as an alert
 * (A11y-labels), so a screen reader hears the step change.
 */
@Composable
private fun StepText(peerName: String, step: Step) {
    val (title, body) =
        when (step) {
            Step.Ask ->
                stringResource(Res.string.pairing_ask_title) to stringResource(Res.string.pairing_ask_body, peerName)
            is Step.ShowPin ->
                stringResource(Res.string.pairing_show_title, peerName) to stringResource(Res.string.pairing_show_body)
            is Step.EnterPin ->
                stringResource(Res.string.pairing_enter_title, peerName) to
                    stringResource(Res.string.pairing_enter_body, peerName)
            Step.SystemSheet,
            Step.Waiting ->
                stringResource(Res.string.pairing_waiting_title, peerName) to
                    stringResource(Res.string.pairing_waiting_body)
            Step.Success ->
                stringResource(Res.string.pairing_success_title) to
                    stringResource(Res.string.pairing_success_body, peerName)
            Step.Failure ->
                stringResource(Res.string.pairing_failure_title) to stringResource(Res.string.pairing_failure_body)
        }
    val announce =
        when (step) {
            Step.SystemSheet,
            Step.Waiting,
            Step.Success -> LiveRegionMode.Polite
            Step.Failure -> LiveRegionMode.Assertive
            else -> null
        }
    Column(
        modifier =
            if (announce == null) {
                Modifier
            } else {
                Modifier.semantics(mergeDescendants = true) { liveRegion = announce }
            },
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The PIN for the other phone, display-small mono in a surface-container-highest box: "482 913" (3 + 3). The space is
 * the only break, so at large text it wraps between the two groups and never truncates. Read digit by digit: "PIN: 4 8
 * 2, 9 1 3".
 */
@Composable
private fun PinBox(pin: String) {
    val groups = pin.chunked(PIN_GROUP)
    val spelled = groups.joinToString(", ") { group -> group.toList().joinToString(" ") }
    val description = stringResource(Res.string.pairing_pin_description, spelled)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            text = groups.joinToString(" "),
            style = MaterialTheme.typography.displaySmall.copy(fontFamily = FontFamily.Monospace),
            textAlign = TextAlign.Center,
            modifier =
                Modifier.clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clearAndSetSemantics {
                        contentDescription = description
                        liveRegion = LiveRegionMode.Polite
                    }
                    .padding(horizontal = 24.dp, vertical = 16.dp),
        )
    }
}

/**
 * The numeric PIN field ("6-digit PIN", headline-small mono) with "Shown on Sam’s phone · 4 of 6 digits" under it. It
 * takes focus when the step opens, so the number keyboard comes up (A11y-focus). Done on the keyboard pairs once all 6
 * digits are in.
 */
@Composable
private fun PinField(
    peerName: String,
    step: Step.EnterPin,
    onPinChanged: (String) -> Unit,
    onPairClicked: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val count = step.pin.length
    val help = stringResource(Res.string.pairing_pin_help, peerName, count)
    val helpDescription = stringResource(Res.string.pairing_pin_help_description, peerName, count)
    TextField(
        value = step.pin,
        onValueChange = onPinChanged,
        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
        textStyle =
            MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 4.sp),
        label = { Text(stringResource(Res.string.pairing_pin_label)) },
        supportingText = {
            Text(text = help, modifier = Modifier.semantics { contentDescription = helpDescription })
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (step.canPair) onPairClicked() }),
    )
}

/**
 * The docked buttons, at the end: Cancel (text) on every step but Success, then Pair, Done or Try again (filled). They
 * wrap onto two lines rather than clip at large text.
 */
@Composable
private fun StepButtons(step: Step, component: PairingComponent, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (step != Step.Success) {
            TextButton(onClick = component::onCancelClicked, contentPadding = ButtonDefaults.SmallContentPadding) {
                Text(stringResource(Res.string.common_cancel))
            }
        }
        when (step) {
            Step.Ask -> FilledButton(stringResource(Res.string.pairing_pair), component::onPairClicked)
            is Step.EnterPin -> {
                val unavailable = stringResource(Res.string.pairing_pair_unavailable)
                FilledButton(
                    label = stringResource(Res.string.pairing_pair),
                    onClick = component::onPairClicked,
                    enabled = step.canPair,
                    // "Pair, unavailable until 6 digits" while it is off.
                    modifier =
                        if (step.canPair) {
                            Modifier
                        } else {
                            Modifier.clearAndSetSemantics {
                                contentDescription = unavailable
                                role = Role.Button
                                disabled()
                            }
                        },
                )
            }
            Step.Success -> FilledButton(stringResource(Res.string.pairing_done), component::onDoneClicked)
            Step.Failure -> FilledButton(stringResource(Res.string.pairing_try_again), component::onTryAgainClicked)
            Step.SystemSheet,
            Step.Waiting,
            is Step.ShowPin -> Unit
        }
    }
}

@Composable
private fun FilledButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = ButtonDefaults.SmallContentPadding,
    ) {
        Text(label)
    }
}

/** Pairing runs and the app waits: on its own, or under the iOS system sheet. */
private val Step.isWaiting: Boolean
    get() = this == Step.Waiting || this == Step.SystemSheet

private const val PIN_GROUP = 3

// The sheet's body: a modal sheet does not draw in a static preview.
@Composable
private fun PairingPreview(state: State, method: Method = Method.SystemSheet, dark: Boolean = false) {
    AppTheme(darkTheme = dark) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            val component = remember { PreviewPairingComponent(state = state, method = method) }
            val model by component.model.subscribeAsState()
            PairingBody(model, component)
        }
    }
}

@Preview @Composable private fun PairingAskPreview() = PairingPreview(State.Ask)

@Preview @Composable private fun PairingAskDarkPreview() = PairingPreview(State.Ask, dark = true)

@Preview @Composable private fun PairingShowPinPreview() = PairingPreview(State.Pin, Method.ShowPin)

@Preview @Composable private fun PairingShowPinDarkPreview() = PairingPreview(State.Pin, Method.ShowPin, dark = true)

@Preview @Composable private fun PairingEnterPinPreview() = PairingPreview(State.Pin, Method.EnterPin)

@Preview @Composable private fun PairingEnterPinDarkPreview() = PairingPreview(State.Pin, Method.EnterPin, dark = true)

@Preview @Composable private fun PairingSystemSheetPreview() = PairingPreview(State.Pin, Method.SystemSheet)

@Preview @Composable private fun PairingWaitingPreview() = PairingPreview(State.Waiting)

@Preview @Composable private fun PairingWaitingDarkPreview() = PairingPreview(State.Waiting, dark = true)

@Preview @Composable private fun PairingSuccessPreview() = PairingPreview(State.Success)

@Preview @Composable private fun PairingSuccessDarkPreview() = PairingPreview(State.Success, dark = true)

@Preview @Composable private fun PairingFailurePreview() = PairingPreview(State.Failure)

@Preview @Composable private fun PairingFailureDarkPreview() = PairingPreview(State.Failure, dark = true)
