package com.yet1other.bit.ui.screens.tab.chats.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getTextLayoutResult
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.yet1other.bit.feature.tab.chats.ChatsComponent.WipeCountdown
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_cancel
import com.yet1other.bit.resources.home_title
import com.yet1other.bit.resources.home_title_label
import com.yet1other.bit.resources.home_wipe_body
import com.yet1other.bit.resources.home_wipe_body_keep_saved
import com.yet1other.bit.resources.home_wipe_cancel_label
import com.yet1other.bit.resources.home_wipe_counting
import com.yet1other.bit.resources.home_wipe_counting_keep_saved
import com.yet1other.bit.resources.home_wipe_stopped
import com.yet1other.bit.resources.home_wipe_stopped_left
import com.yet1other.bit.resources.wipe_covered
import com.yet1other.bit.resources.wipe_progress_left
import com.yet1other.bit.ui.common.refuseCoveredTouches
import com.yet1other.bit.ui.common.rememberAppMotion
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * "bitMessages" at the left of the top row (Chats2.dc.html). A press of half a second starts the countdown to the wipe
 * (ADR-039, amendment of 2026-12-22); the finger may lift then. While it runs the title fills with the error colour from
 * the left. Nothing on screen hints at the press; a screen reader hears it and has it as an action.
 *
 * A touch through another app's window starts nothing ([refuseCoveredTouches]), and [onTouchRefused] says why.
 */
@Composable
internal fun WipeTitle(
    countdown: WipeCountdown,
    onLongPressed: () -> Unit,
    onTouchRefused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val style = WipeTitleStyle
    // A title is never cut: with the largest text sizes it goes only as big as its room allows.
    val autoSize = TextAutoSize.StepBased(minFontSize = 4.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp)
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val title = stringResource(Res.string.home_title)
    val label = stringResource(Res.string.home_title_label)
    val pressed by rememberUpdatedState(onLongPressed)
    val timeLeft = rememberTimeLeft(countdown)
    Box(
        modifier = modifier
            .heightIn(min = AppTokens.Size.touchTarget)
            .clearAndSetSemantics {
                contentDescription = label
                heading()
                getTextLayoutResult { results -> layout?.let(results::add) ?: false }
                onLongClick {
                    pressed()
                    true
                }
            }
            .refuseCoveredTouches(onTouchRefused)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    val ended = withTimeoutOrNull(LONG_PRESS_MILLIS) {
                        waitForUpOrCancellation()
                        true
                    }
                    if (ended == null) {
                        pressed()
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = title,
            style = style,
            color = colors.onSurface,
            autoSize = autoSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { layout = it },
        )
        if (countdown is WipeCountdown.Running) {
            Text(
                text = title,
                style = style,
                color = colors.error,
                autoSize = autoSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.drawWithContent {
                    clipRect(right = size.width * (1f - timeLeft.value)) { this@drawWithContent.drawContent() }
                },
            )
        }
    }
}

internal val WipeTitleStyle: TextStyle
    @Composable get() = MaterialTheme.typography.titleLargeEmphasized

/** What Chats2 waits for before the countdown starts; not the platform's long press, which the user can change. */
private const val LONG_PRESS_MILLIS = 500L

/**
 * Calls [onLost] when the window loses the focus it had, which on Android is all that tells of the notification shade
 * over the app. A window that has no focus yet, as after a rotation, has lost nothing.
 */
@Composable
internal fun WindowFocusLostEffect(onLost: () -> Unit) {
    val window = LocalWindowInfo.current
    val lost by rememberUpdatedState(onLost)
    LaunchedEffect(window) {
        var had = false
        snapshotFlow { window.isWindowFocused }.collect { focused ->
            if (had && !focused) lost()
            had = focused
        }
    }
}

/**
 * What the countdown from the title says, over the tab bar: the seconds with Cancel, then "Nothing erased". A swipe on
 * the countdown is a Cancel too. [touchRefused] says instead why the press on the title did nothing.
 *
 * The notices go by themselves, but only while the app is on screen and has the focus: the one about a countdown that
 * stopped with the screen, or under the shade, has to be there when the user comes back.
 */
@Composable
internal fun WipeSnackbar(
    countdown: WipeCountdown,
    touchRefused: Boolean,
    onCancel: () -> Unit,
    onNoticeDismissed: () -> Unit,
    onRefusalDismissed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = rememberAppMotion()
    val shown = when (countdown) {
        is WipeCountdown.Running -> Shown.Counting(countdown)
        is WipeCountdown.Stopped -> Shown.Stopped(countdown.leftScreen)
        WipeCountdown.Hidden -> if (touchRefused) Shown.Refused else null
    }
    AnimatedContent(
        targetState = shown,
        modifier = modifier,
        transitionSpec = { motion.fadeEnter() togetherWith motion.fadeExit() },
        contentAlignment = Alignment.BottomCenter,
        contentKey = { it?.let { content -> content::class } },
        label = "home-wipe",
    ) { content ->
        when (content) {
            is Shown.Counting -> CountdownSnackbar(content.countdown, onCancel)
            is Shown.Stopped -> Notice(
                text = stringResource(
                    if (content.leftScreen) Res.string.home_wipe_stopped_left else Res.string.home_wipe_stopped,
                ),
                onDismissed = onNoticeDismissed,
            )
            Shown.Refused -> Notice(stringResource(Res.string.wipe_covered), onDismissed = onRefusalDismissed)
            null -> Spacer(Modifier.fillMaxWidth())
        }
    }
}

private sealed interface Shown {
    data class Counting(val countdown: WipeCountdown.Running) : Shown
    data class Stopped(val leftScreen: Boolean) : Shown
    data object Refused : Shown
}

/** "Erasing all data in 4 s": the seconds in a ring, Cancel, and a line that runs out. One strong tick a second. */
@Composable
private fun CountdownSnackbar(countdown: WipeCountdown.Running, onCancel: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(countdown.secondsLeft) { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }

    val cancel by rememberUpdatedState(onCancel)
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val swipe = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
    // The target and not the settled value: that one comes only after the snackbar has flown off, and the last second
    // could end first. Stopping while the finger is still down errs on the safe side.
    LaunchedEffect(swipe) {
        snapshotFlow { swipe.targetValue }.collect { if (it != SwipeToDismissBoxValue.Settled) cancel() }
    }
    SwipeToDismissBox(
        state = swipe,
        backgroundContent = { },
        modifier = Modifier.padding(horizontal = AppTokens.Spacing.space200, vertical = AppTokens.Spacing.space200),
    ) {
        CountdownCard(countdown, onCancel)
    }
}

@Composable
private fun CountdownCard(countdown: WipeCountdown.Running, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    // The dark theme's error is a pale pink, and the snackbar is light there.
    val danger = if (colors.inverseSurface.luminance() > 0.5f) colors.errorContainer else colors.error
    val seconds = countdown.secondsLeft
    val timeLeft = rememberTimeLeft(countdown)
    val spoken = pluralStringResource(Res.plurals.wipe_progress_left, seconds, seconds)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraSmall,
        color = colors.inverseSurface,
        contentColor = colors.inverseOnSurface,
        shadowElevation = AppTokens.Elevation.level3,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .heightIn(min = 68.dp)
                    .padding(start = 12.dp, end = AppTokens.Spacing.space100, top = 10.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .sizeIn(minWidth = 40.dp, minHeight = 40.dp)
                        .border(3.dp, danger, CircleShape)
                        .clearAndSetSemantics { },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(seconds.toString(), style = typography.titleLargeEmphasized)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(
                            if (countdown.keepsSaved) {
                                Res.string.home_wipe_counting_keep_saved
                            } else {
                                Res.string.home_wipe_counting
                            },
                            seconds,
                        ),
                        style = typography.titleSmall,
                        // Read again every second, so in as few words as it takes.
                        modifier = Modifier.clearAndSetSemantics {
                            contentDescription = spoken
                            liveRegion = LiveRegionMode.Assertive
                        },
                    )
                    Text(
                        text = stringResource(
                            if (countdown.keepsSaved) Res.string.home_wipe_body_keep_saved else Res.string.home_wipe_body,
                        ),
                        style = typography.bodySmall,
                        color = colors.inverseOnSurface.copy(alpha = 0.8f),
                    )
                }
                val cancelLabel = stringResource(Res.string.home_wipe_cancel_label)
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.semantics { contentDescription = cancelLabel },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.inversePrimary),
                ) {
                    Text(stringResource(Res.string.common_cancel), Modifier.clearAndSetSemantics { })
                }
            }
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(danger.copy(alpha = 0.3f))
                    .drawBehind { drawRect(danger, size = Size(size.width * timeLeft.value, size.height)) },
            )
        }
    }
}

@Composable
private fun Notice(text: String, onDismissed: () -> Unit) {
    val dismissed by rememberUpdatedState(onDismissed)
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val onScreen = lifecycle.isAtLeast(Lifecycle.State.RESUMED) && LocalWindowInfo.current.isWindowFocused
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(text, onScreen) {
        if (!onScreen) return@LaunchedEffect
        val millis = accessibility?.calculateRecommendedTimeoutMillis(NOTICE_MILLIS, containsText = true) ?: NOTICE_MILLIS
        delay(millis)
        dismissed()
    }
    Snackbar(
        modifier = Modifier
            .padding(AppTokens.Spacing.space200)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(text)
    }
}

/** As long as the design's notice and Material's short snackbar. */
private const val NOTICE_MILLIS = 4_000L

/**
 * The part of the countdown that is left, 1 to 0. The seconds come from the component and the time between them is
 * drawn, so a list that is built again in the middle (a rotation) goes on from the second it is at. Under reduce motion
 * it steps once a second.
 */
@Composable
private fun rememberTimeLeft(countdown: WipeCountdown): State<Float> {
    val reduceMotion = rememberAppMotion().reduceMotion
    val running = countdown as? WipeCountdown.Running
    val left = remember { Animatable(running.left()) }
    LaunchedEffect(running, reduceMotion) {
        left.snapTo(running.left())
        if (running != null && !reduceMotion) {
            left.animateTo((running.secondsLeft - 1f) / running.seconds, tween(1_000, easing = LinearEasing))
        }
    }
    return left.asState()
}

private fun WipeCountdown.Running?.left(): Float = this?.let { it.secondsLeft.toFloat() / it.seconds } ?: 1f
