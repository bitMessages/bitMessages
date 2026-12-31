package com.yet1other.bit.ui.screens.wipe

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.wipe.PreviewWipeComponent
import com.yet1other.bit.feature.wipe.WipeComponent
import com.yet1other.bit.feature.wipe.WipeComponent.State
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_cancel
import com.yet1other.bit.resources.ic_close
import com.yet1other.bit.resources.ic_delete_forever
import com.yet1other.bit.resources.ic_error
import com.yet1other.bit.resources.wipe_body
import com.yet1other.bit.resources.wipe_body_keep_saved
import com.yet1other.bit.resources.wipe_close
import com.yet1other.bit.resources.wipe_covered
import com.yet1other.bit.resources.wipe_failed_body
import com.yet1other.bit.resources.wipe_failed_title
import com.yet1other.bit.resources.wipe_hold
import com.yet1other.bit.resources.wipe_hold_description
import com.yet1other.bit.resources.wipe_hold_description_keep_saved
import com.yet1other.bit.resources.wipe_progress
import com.yet1other.bit.resources.wipe_progress_left
import com.yet1other.bit.resources.wipe_screen_title
import com.yet1other.bit.resources.wipe_title
import com.yet1other.bit.resources.wipe_title_keep_saved
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.FloatingTopBar
import com.yet1other.bit.ui.common.HideOtherWindows
import com.yet1other.bit.ui.common.WindowFocusLostEffect
import com.yet1other.bit.ui.common.focusRing
import com.yet1other.bit.ui.common.refuseCoveredTouches
import com.yet1other.bit.ui.common.rememberAppMotion
import kotlin.math.ceil
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * C11 emergency wipe (Wipe.dc.html, Wipe-states): Close ("Close without erasing"; not shown after a failed wipe, like
 * Cancel, since only a new hold can end that screen), the delete_forever circle (the error icon after a failed wipe),
 * "Erase everything?" or "Wipe did not finish" and the body, then the 96 dp "Hold to erase" button in the error colour
 * with the hold progress above it while it runs, and Cancel. The hold is timed by the component: pressing calls
 * [WipeComponent.onHoldStarted], lifting the finger (or leaving the button) [WipeComponent.onHoldReleased]. One strong
 * haptic when erasing starts; the corner morph is dropped under reduce motion, the progress bar stays.
 *
 * An erase that no hold here started shows only the icon and the full bar ([WipeComponent.Model.asks]).
 *
 * Opened while the countdown of the bitMessages title runs (ADR-039, amendment of 2026-12-22), the screen shows that
 * countdown: the hold button is off, and Close, Cancel and Back stop it.
 *
 * A touch on the hold button through another app's window erases nothing, and a line over the button says why
 * ([refuseCoveredTouches]). Close and Cancel work under any window. From Android 12 no such window is shown over this
 * screen at all ([HideOtherWindows]).
 */
@Composable
fun WipeContent(component: WipeComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val state = model.state
    val failed = state == State.Failed
    val erasing = state == State.Erasing
    val haptics = LocalHapticFeedback.current
    var touchRefused by remember { mutableStateOf(false) }
    val screenTitle = stringResource(Res.string.wipe_screen_title)

    HideOtherWindows()
    WindowFocusLostEffect(component::onWindowFocusLost)
    LaunchedEffect(erasing) {
        if (erasing) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    Surface(
        modifier = modifier.fillMaxSize().semantics { paneTitle = screenTitle },
        color = MaterialTheme.colorScheme.surface,
    ) {
        if (!model.asks) {
            Erasing()
            return@Surface
        }
        Column(Modifier.fillMaxSize()) {
            FloatingTopBar(
                navigationIcon = {
                    // After a failed step there is no way out but a new hold (WipeComponent.Model.canLeave).
                    if (model.canLeave) {
                        CircleIconButton(
                            painter = painterResource(Res.drawable.ic_close),
                            contentDescription = stringResource(Res.string.wipe_close),
                            onClick = component::onCloseClicked,
                            enabled = !erasing,
                        )
                    }
                },
            )
            WipeMessage(
                failed = failed,
                keepsSaved = model.keepsSaved,
                modifier =
                    Modifier.weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 32.dp, end = 32.dp, top = 16.dp, bottom = 16.dp),
            )
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                        )
                        .padding(start = 32.dp, end = 32.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (state) {
                    State.Ready,
                    State.Failed -> Unit
                    is State.Holding -> WipeProgress(state.progress, secondsLeft(state.progress, model.holdMillis))
                    is State.CountingDown ->
                        WipeProgress(1f - state.secondsLeft.toFloat() / state.seconds, state.secondsLeft)
                    State.Erasing -> WipeProgress(progress = 1f, secondsLeft = null)
                }
                if (touchRefused) CoveredLine()
                HoldButton(
                    holding = state is State.Holding || erasing,
                    enabled = !erasing && state !is State.CountingDown,
                    holdMillis = model.holdMillis,
                    keepsSaved = model.keepsSaved,
                    onHoldStarted = {
                        touchRefused = false
                        component.onHoldStarted()
                    },
                    onHoldReleased = component::onHoldReleased,
                    onTouchRefused = { touchRefused = true },
                )
                if (model.canLeave) {
                    TextButton(onClick = component::onCloseClicked, enabled = !erasing) {
                        Text(stringResource(Res.string.common_cancel))
                    }
                }
            }
        }
    }
}

/**
 * The erase that no hold here started ([WipeComponent.Model.asks]): the icon and the full bar, with nothing to read as
 * a question and nothing to press.
 */
@Composable
private fun Erasing() {
    Column(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterVertically),
    ) {
        WipeCircle(failed = false)
        WipeProgress(progress = 1f, secondsLeft = null)
    }
}

/** The 64 dp error-container circle: delete_forever, or the error icon after a failed wipe. */
@Composable
private fun WipeCircle(failed: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.size(64.dp).clip(CircleShape).background(colors.errorContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(if (failed) Res.drawable.ic_error else Res.drawable.ic_delete_forever),
            contentDescription = null,
            tint = colors.onErrorContainer,
            modifier = Modifier.size(AppTokens.Size.iconLarge),
        )
    }
}

/**
 * The 64 dp error-container circle, the title (a heading) and the body; after a failed wipe, an assertive alert. With
 * "Also erase Saved messages" off ([keepsSaved]) the ready frame says that Saved messages usually stay and can show who
 * the user talks to, instead of "Erase everything?" (ADR-052).
 */
@Composable
private fun WipeMessage(failed: Boolean, keepsSaved: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        WipeCircle(failed)
        Column(
            modifier =
                if (failed) {
                    Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive }
                } else {
                    Modifier
                },
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text =
                    stringResource(
                        when {
                            failed -> Res.string.wipe_failed_title
                            keepsSaved -> Res.string.wipe_title_keep_saved
                            else -> Res.string.wipe_title
                        },
                    ),
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text =
                    stringResource(
                        when {
                            failed -> Res.string.wipe_failed_body
                            keepsSaved -> Res.string.wipe_body_keep_saved
                            else -> Res.string.wipe_body
                        },
                    ),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

private fun secondsLeft(progress: Float, holdMillis: Long): Int =
    ceil((1f - progress.coerceIn(0f, 1f)) * holdMillis / 1000.0).toInt().coerceAtLeast(1)

/**
 * The progress of the hold or of the countdown ("Wipe hold progress"), with "Erasing in 2 seconds" said as it changes;
 * [secondsLeft] is null once erasing has started. The value comes from the component; it keeps running under reduce
 * motion (a flat bar instead of the wave).
 */
@Composable
private fun WipeProgress(progress: Float, secondsLeft: Int?) {
    val motion = rememberAppMotion()
    val label = stringResource(Res.string.wipe_progress)
    val left = secondsLeft?.let { pluralStringResource(Res.plurals.wipe_progress_left, it, it) }
    val barModifier =
        Modifier.fillMaxWidth().semantics {
            contentDescription = label
            if (left != null) stateDescription = left
            liveRegion = LiveRegionMode.Assertive
        }
    if (motion.reduceMotion) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = barModifier,
            color = MaterialTheme.colorScheme.error,
        )
    } else {
        LinearWavyProgressIndicator(
            progress = { progress },
            modifier = barModifier,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/** Why the button did nothing, read at once by a screen reader. */
@Composable
private fun CoveredLine() {
    Text(
        text = stringResource(Res.string.wipe_covered),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Assertive },
    )
}

/**
 * "Hold to erase": 96 dp high, full width, error / on-error, extra-large corners that tighten to large while the hold
 * runs (not under reduce motion). Pointer down starts the hold and up or leaving the button releases it; a keyboard's
 * Space or Enter does the same. A cancelled gesture, a lost focus or the button leaving the composition also releases
 * it, so a hold never outlives the press across a rotation. Screen readers hear "Erase all data. Double tap and hold
 * for 3 seconds." (with Saved messages kept, "Erase chats and your identity...") and get no click action: the hold is
 * the confirmation.
 */
@Composable
private fun HoldButton(
    holding: Boolean,
    enabled: Boolean,
    holdMillis: Long,
    keepsSaved: Boolean,
    onHoldStarted: () -> Unit,
    onHoldReleased: () -> Unit,
    onTouchRefused: () -> Unit,
) {
    val motion = rememberAppMotion()
    val colors = MaterialTheme.colorScheme
    val corner by
        animateDpAsState(
            targetValue = if (holding && !motion.reduceMotion) AppTokens.Corner.large else AppTokens.Corner.extraLarge,
            animationSpec = motion.fastSpatial(),
        )
    val shape = RoundedCornerShape(corner)
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val seconds = (holdMillis / 1000.0).roundToInt()
    val description =
        pluralStringResource(
            if (keepsSaved) Res.plurals.wipe_hold_description_keep_saved else Res.plurals.wipe_hold_description,
            seconds,
            seconds,
        )
    val currentEnabled by rememberUpdatedState(enabled)
    val start by rememberUpdatedState(onHoldStarted)
    val release by rememberUpdatedState(onHoldReleased)
    var keyHeld by remember { mutableStateOf(false) }
    // The button leaves the screen while a key holds it (a rotation, the screen closing): release with it.
    DisposableEffect(Unit) {
        onDispose { if (keyHeld) release() }
    }
    val container = if (enabled) colors.error else colors.onSurface.copy(alpha = AppTokens.Opacity.disabledContainer)
    val content = if (enabled) colors.onError else colors.onSurface.copy(alpha = AppTokens.Opacity.disabledContent)
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 96.dp)
                .focusRing(focused, shape, colors.primary)
                .clip(shape)
                .background(container)
                .clearAndSetSemantics {
                    contentDescription = description
                    role = Role.Button
                    if (!enabled) disabled()
                }
                .onKeyEvent { event ->
                    val holdKey =
                        event.key == Key.Spacebar ||
                            event.key == Key.Enter ||
                            event.key == Key.NumPadEnter ||
                            event.key == Key.DirectionCenter
                    if (!holdKey || !currentEnabled) return@onKeyEvent false
                    when (event.type) {
                        KeyEventType.KeyDown ->
                            if (!keyHeld) {
                                keyHeld = true
                                start()
                            }
                        KeyEventType.KeyUp ->
                            if (keyHeld) {
                                keyHeld = false
                                release()
                            }
                    }
                    true
                }
                .onFocusChanged { focus ->
                    // A key hold that loses focus before its KeyUp would never be released.
                    if (!focus.isFocused && keyHeld) {
                        keyHeld = false
                        release()
                    }
                }
                .focusable(enabled = enabled, interactionSource = interactions)
                .refuseCoveredTouches(onTouchRefused)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (!currentEnabled) return@awaitEachGesture
                        down.consume()
                        try {
                            start()
                            waitForUpOrCancellation()?.consume()
                        } finally {
                            // Also when the gesture is cancelled because the view goes (a rotation, a theme change):
                            // the press must not outlive the finger that made it. Once erasing has started the release
                            // changes nothing.
                            release()
                        }
                    }
                }
                .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_delete_forever),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(28.dp),
        )
        Text(
            text = stringResource(Res.string.wipe_hold),
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = content,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun WipePreview(state: PreviewWipeComponent.State, dark: Boolean, keepsSaved: Boolean = false) {
    AppTheme(darkTheme = dark) {
        WipeContent(remember(state, keepsSaved) { PreviewWipeComponent(state, keepsSaved) })
    }
}

@Preview @Composable private fun WipeReadyPreview() = WipePreview(PreviewWipeComponent.State.Ready, dark = false)

@Preview @Composable private fun WipeReadyDarkPreview() = WipePreview(PreviewWipeComponent.State.Ready, dark = true)

@Preview
@Composable
private fun WipeKeepsSavedPreview() = WipePreview(PreviewWipeComponent.State.Ready, dark = false, keepsSaved = true)

@Preview @Composable private fun WipeHoldingPreview() = WipePreview(PreviewWipeComponent.State.Holding, dark = false)

@Preview @Composable private fun WipeHoldingDarkPreview() = WipePreview(PreviewWipeComponent.State.Holding, dark = true)

@Preview @Composable private fun WipeErrorPreview() = WipePreview(PreviewWipeComponent.State.Error, dark = false)

@Preview @Composable private fun WipeErrorDarkPreview() = WipePreview(PreviewWipeComponent.State.Error, dark = true)
