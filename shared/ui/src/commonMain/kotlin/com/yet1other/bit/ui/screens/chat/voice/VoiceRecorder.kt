package com.yet1other.bit.ui.screens.chat.voice

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.voice.PreviewVoiceRecorderComponent
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent.Phase
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.FloatingBarDefaults
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.chat.component.Waveform
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Slide left this far to cancel, up this far to lock (Voice-recorder.dc.html). */
private val CancelDistance = 120.dp
private val LockDistance = 80.dp

/**
 * The finger that holds the mic. The mic marks it on press ([voiceHoldStart]); the bottom area that holds both the
 * composer and the recorder follows it ([voiceHoldTracking]), so the gesture survives the composer being replaced by
 * the recorder. [dragX] / [dragY] (px, start-negative / up-negative) move the recorder's mic.
 */
@Stable
internal class VoiceHoldState {
    internal var pointer: PointerId? = null
    var dragX by mutableFloatStateOf(0f)
        internal set

    var dragY by mutableFloatStateOf(0f)
        internal set

    /** The finger that slid the recording away is still down: until it lifts, the mic takes no press. */
    internal var cancelled = false

    internal fun reset() {
        cancelled = false
        pointer = null
        dragX = 0f
        dragY = 0f
    }
}

@Composable internal fun rememberVoiceHoldState(): VoiceHoldState = remember { VoiceHoldState() }

/**
 * On the mic: a press marks the finger and calls [onPress] (the recorder opens in Holding). The press is taken in the
 * first pass, before the button under this modifier sees it: the button's click would take the touch and fire on the
 * lift, opening the recorder with no finger on it. The button keeps its click for screen readers and keyboards.
 */
internal fun Modifier.voiceHoldStart(state: VoiceHoldState, onPress: () -> Unit): Modifier =
    pointerInput(state, onPress) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            down.consume()
            // Another finger on the mic that came back: nothing would follow it.
            if (state.cancelled) return@awaitEachGesture
            state.reset()
            state.pointer = down.id
            onPress()
        }
    }

/**
 * On the bottom area: follows the finger [VoiceHoldState] marked. 120 dp toward the start cancels at once (a tick; the
 * rest of the touch does nothing), 80 dp up locks (a tick, then hands free), lifting the finger releases. One move past
 * both lines cancels. A touch the system cancels (it arrives as an up already consumed) cancels the hold, and so does
 * the gesture ending any other way (the finger's pointer gone from the event, the bottom area leaving the screen, the
 * tracking restarting): a hold that neither released nor locked never goes on recording and is never sent. [recorder]
 * must read the slot directly (Decompose `Value.value`), so a quick tap still reaches it.
 */
internal fun Modifier.voiceHoldTracking(
    state: VoiceHoldState,
    haptics: HapticFeedback,
    rtl: Boolean,
    recorder: () -> VoiceRecorderComponent?,
): Modifier =
    pointerInput(state, rtl) {
        val cancelPx = CancelDistance.toPx()
        val lockPx = LockDistance.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (state.pointer != down.id) return@awaitEachGesture
            // Released, locked or slid away: the recorder was told. Anything else that ends the gesture cancels the
            // hold.
            var settled = false
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        settled = true
                        // An up that comes consumed is the system cancelling the touch, not the finger: never a send.
                        if (change.isConsumed) recorder()?.onHoldCancelled() else recorder()?.onReleased()
                        change.consume()
                        break
                    }
                    change.consume()
                    val dx = (change.position.x - down.position.x).let { if (rtl) -it else it }
                    val dy = change.position.y - down.position.y
                    state.dragX = dx.coerceAtMost(0f)
                    state.dragY = dy.coerceAtMost(0f)
                    if (-dx >= cancelPx) {
                        settled = true
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        state.reset()
                        state.cancelled = true
                        recorder()?.onHoldCancelled()
                        consumeUntilLifted(down.id)
                        break
                    }
                    if (-dy >= lockPx) {
                        settled = true
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        recorder()?.onLocked()
                        break
                    }
                }
            } finally {
                // Also when the gesture's coroutine is cancelled: the bottom area left the screen mid-hold.
                if (!settled) recorder()?.onHoldCancelled()
                state.reset()
            }
        }
    }

/** Takes the rest of the touch of [pointer], so that nothing under the finger or around it reacts to it. */
private suspend fun AwaitPointerEventScope.consumeUntilLifted(pointer: PointerId) {
    do {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == pointer } ?: return
        change.consume()
    } while (change.pressed)
}

/**
 * The voice recorder in place of the composer row (Voice-recorder.dc.html phases 2-6). Holding: "Hold to record…" while
 * the mic grows to 64 dp. Recording: red dot, timer, live waveform and "‹ Cancel", the lock pill above the mic and a
 * ring that follows the level. Locked: two rows with Delete, Pause and Send. Review: play and the whole waveform, then
 * Delete, record more and Send. Under reduce motion: no ring, no blink, no scrolling; the waveform fills in place and
 * phases fade. [sendLabel] names Send for a screen reader, [reviewLabel] the finished recording (with its length).
 * [holdState] moves the mic with the finger (the screen passes the one its gesture uses).
 */
@Composable
internal fun VoiceRecorder(
    component: VoiceRecorderComponent,
    sendLabel: String,
    reviewLabel: StringResource,
    modifier: Modifier = Modifier,
    holdState: VoiceHoldState? = null,
) {
    val model by component.model.subscribeAsState()
    val motion = rememberAppMotion()
    val twoRows = model.phase == Phase.Locked || model.phase == Phase.Review
    AnimatedContent(
        targetState = twoRows,
        modifier =
            modifier
                .fillMaxWidth()
                .windowInsetsPadding(FloatingBarDefaults.bottomWindowInsets)
                .padding(FloatingBarDefaults.BarPadding),
        transitionSpec = { fadeIn(motion.defaultEffects()) togetherWith fadeOut(motion.fastEffects()) },
        label = "recorderRows",
    ) { expanded ->
        if (expanded) {
            HandsFreePanel(model, sendLabel, reviewLabel, component)
        } else {
            HoldRow(model, holdState)
        }
    }
}

/** Holding and Recording: the pill and the 64 dp mic under the finger. */
@Composable
private fun HoldRow(model: VoiceRecorderComponent.Model, holdState: VoiceHoldState?) {
    val colors = MaterialTheme.colorScheme
    val motion = rememberAppMotion()
    Row(verticalAlignment = Alignment.Bottom) {
        RecorderPill(Modifier.weight(1f).padding(4.dp)) {
            when (model.phase) {
                Phase.Holding ->
                    Text(
                        stringResource(Res.string.chat_rec_hold),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                else -> {
                    RecordingDot()
                    Timer(model.elapsed, model.nearLimit)
                    Waveform(
                        levels = model.levels,
                        color = colors.primary,
                        alignEnd = !motion.reduceMotion,
                        fadeStart = !motion.reduceMotion,
                        modifier = Modifier.weight(1f).height(24.dp),
                    )
                    Row(
                        modifier =
                            Modifier.graphicsLayer {
                                // The hint fades as the finger slides toward it (first 60 dp).
                                val drag = -(holdState?.dragX ?: 0f)
                                alpha = 1f - 0.6f * (drag / 60.dp.toPx()).coerceIn(0f, 1f)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painterResource(Res.drawable.ic_chevron_left),
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(AppTokens.Size.iconMedium),
                        )
                        Text(
                            stringResource(Res.string.chat_rec_cancel),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        HoldMic(model, holdState)
    }
}

/** The 64 dp mic that grows from 40 dp, the level ring behind it and, while recording, the lock pill above. */
@Composable
private fun HoldMic(model: VoiceRecorderComponent.Model, holdState: VoiceHoldState?) {
    val colors = MaterialTheme.colorScheme
    val motion = rememberAppMotion()
    val grow = remember { Animatable(if (motion.reduceMotion) 64f else 40f) }
    LaunchedEffect(Unit) { grow.animateTo(64f, motion.fastSpatial()) }
    val level = model.levels.lastOrNull() ?: 0f
    val ring by animateFloatAsState(1f + 0.5f * level.coerceIn(0f, 1f), motion.fastEffects(), label = "ring")
    Box(
        modifier =
            Modifier.size(72.dp).offset { IntOffset((holdState?.dragX ?: 0f).roundToInt(), 0) }.clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (model.phase == Phase.Recording) {
            LockPill(Modifier.offset { IntOffset(0, (-84.dp.toPx() + (holdState?.dragY ?: 0f)).roundToInt()) })
            if (!motion.reduceMotion) {
                Box(
                    Modifier.size(64.dp)
                        .graphicsLayer {
                            scaleX = ring
                            scaleY = ring
                        }
                        .clip(CircleShape)
                        .background(colors.primaryContainer),
                )
            }
        }
        Box(
            modifier =
                Modifier.graphicsLayer {
                        val scale = grow.value / 64f
                        scaleX = scale
                        scaleY = scale
                    }
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(colors.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(Res.drawable.ic_mic_filled),
                contentDescription = null,
                tint = colors.onPrimary,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
        }
    }
}

/** 40 x 88 dp pill above the mic: lock_open over a chevron up. */
@Composable
private fun LockPill(modifier: Modifier) {
    Surface(
        modifier = modifier.requiredSize(width = 40.dp, height = 88.dp),
        shape = CircleShape,
        color = FloatingBarDefaults.containerColor,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shadowElevation = FloatingBarDefaults.ShadowElevation,
        border = FloatingBarDefaults.border(),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            Icon(
                painterResource(Res.drawable.ic_lock_open),
                contentDescription = null,
                modifier = Modifier.size(AppTokens.Size.iconMedium),
            )
            Icon(
                painterResource(Res.drawable.ic_keyboard_arrow_up),
                contentDescription = null,
                modifier = Modifier.size(AppTokens.Size.iconMedium),
            )
        }
    }
}

/**
 * Review: a tap or a drag on the waveform plays on from there (RTL measures from the right edge, as the bars run).
 * Screen readers get the same as a progress they can set.
 */
@Composable
private fun Modifier.seekable(position: Float, onSeek: (Float) -> Unit): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return seekable(position, rtl, onSeek)
}

private fun Modifier.seekable(position: Float, rtl: Boolean, onSeek: (Float) -> Unit): Modifier =
    this.pointerInput(onSeek, rtl) {
            detectTapGestures { offset -> onSeek(share(offset.x, size.width, rtl)) }
        }
        .pointerInput(onSeek, rtl) {
            detectHorizontalDragGestures { change, _ -> onSeek(share(change.position.x, size.width, rtl)) }
        }
        .semantics {
            progressBarRangeInfo = ProgressBarRangeInfo(position, 0f..1f)
            setProgress { target ->
                onSeek(target.coerceIn(0f, 1f))
                true
            }
        }

private fun share(x: Float, width: Int, rtl: Boolean): Float {
    if (width <= 0) return 0f
    val share = (x / width).coerceIn(0f, 1f)
    return if (rtl) 1f - share else share
}

/** Locked and Review: the recording on the first row, the buttons on the second. */
@Composable
private fun HandsFreePanel(
    model: VoiceRecorderComponent.Model,
    sendLabel: String,
    reviewLabel: StringResource,
    component: VoiceRecorderComponent,
) {
    val colors = MaterialTheme.colorScheme
    val review = model.phase == Phase.Review
    val label = stringResource(if (review) reviewLabel else Res.string.chat_rec_recording, model.elapsed)
    Surface(
        modifier = Modifier.fillMaxWidth().padding(4.dp),
        shape = RoundedCornerShape(AppTokens.Corner.extraLarge),
        color = FloatingBarDefaults.containerColor,
        contentColor = colors.onSurface,
        shadowElevation = FloatingBarDefaults.ShadowElevation,
        border = FloatingBarDefaults.border(),
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier =
                    Modifier.fillMaxWidth().heightIn(min = AppTokens.Size.touchTarget).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (review) {
                    CircleIconButton(
                        painter =
                            painterResource(
                                if (model.playing) Res.drawable.ic_pause_filled else Res.drawable.ic_play_arrow_filled,
                            ),
                        contentDescription =
                            stringResource(if (model.playing) Res.string.chat_rec_pause else Res.string.chat_rec_play),
                        onClick = component::onPlayClicked,
                        elevated = false,
                    )
                    Waveform(
                        levels = model.levels,
                        color = colors.primary,
                        played = model.position,
                        modifier =
                            Modifier.weight(1f).height(24.dp).seekable(model.position, component::onSeek).semantics {
                                contentDescription = label
                            },
                    )
                    Timer(model.elapsed, model.nearLimit)
                } else {
                    Row(
                        modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = label },
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RecordingDot()
                        Timer(model.elapsed, model.nearLimit)
                        Waveform(
                            levels = model.levels,
                            color = colors.primary,
                            alignEnd = true,
                            fadeStart = true,
                            modifier = Modifier.weight(1f).height(24.dp),
                        )
                        Icon(
                            painterResource(Res.drawable.ic_lock_filled),
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(AppTokens.Size.iconMedium),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleIconButton(
                    painter = painterResource(Res.drawable.ic_delete),
                    contentDescription = stringResource(Res.string.chat_rec_delete),
                    onClick = component::onDeleteClicked,
                    elevated = false,
                )
                if (review) {
                    CircleIconButton(
                        painter = painterResource(Res.drawable.ic_mic),
                        contentDescription = stringResource(Res.string.chat_rec_record_more),
                        onClick = component::onRecordMoreClicked,
                        elevated = false,
                    )
                } else {
                    CircleIconButton(
                        painter = painterResource(Res.drawable.ic_pause_filled),
                        contentDescription = stringResource(Res.string.chat_rec_stop),
                        onClick = component::onStopClicked,
                        elevated = false,
                    )
                }
                FilledIconButton(
                    onClick = component::onSendClicked,
                    modifier = Modifier.size(56.dp),
                    shape = CircleShape,
                ) {
                    Icon(
                        painterResource(Res.drawable.ic_send),
                        contentDescription = sendLabel,
                        modifier = Modifier.size(AppTokens.Size.icon),
                    )
                }
            }
        }
    }
}

/** The recorder's field-shaped pill (48 dp, 28 dp corners, floating). */
@Composable
private fun RecorderPill(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(AppTokens.Corner.extraLarge),
        color = FloatingBarDefaults.containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = FloatingBarDefaults.ShadowElevation,
        border = FloatingBarDefaults.border(),
    ) {
        Row(
            modifier =
                Modifier.heightIn(min = AppTokens.Size.composerField)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** The 10 dp red dot; blinks once a second (steady under reduce motion). */
@Composable
private fun RecordingDot() {
    val motion = rememberAppMotion()
    val alpha =
        if (motion.reduceMotion) {
            1f
        } else {
            val blink = rememberInfiniteTransition(label = "dot")
            val value by
                blink.animateFloat(
                    initialValue = 1f,
                    targetValue = 0.2f,
                    animationSpec = infiniteRepeatable(tween(500, easing = LinearEasing), RepeatMode.Reverse),
                    label = "dotAlpha",
                )
            value
        }
    Box(
        Modifier.size(10.dp)
            .graphicsLayer { this.alpha = alpha }
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.error),
    )
}

/** "0:07" in tabular figures; error colour from 50 s. */
@Composable
private fun Timer(elapsed: String, alert: Boolean) {
    Text(
        elapsed,
        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
        color = if (alert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        modifier = Modifier.widthIn(min = 40.dp),
    )
}

@Composable
private fun RecorderPreview(phase: Phase, dark: Boolean) {
    AppTheme(darkTheme = dark) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            VoiceRecorder(
                PreviewVoiceRecorderComponent(phase = phase),
                sendLabel = stringResource(Res.string.chat_rec_send),
                reviewLabel = Res.string.chat_rec_review,
            )
        }
    }
}

@Preview @Composable private fun VoiceRecorderHoldingPreview() = RecorderPreview(Phase.Holding, dark = false)

@Preview @Composable private fun VoiceRecorderRecordingPreview() = RecorderPreview(Phase.Recording, dark = false)

@Preview @Composable private fun VoiceRecorderRecordingDarkPreview() = RecorderPreview(Phase.Recording, dark = true)

@Preview @Composable private fun VoiceRecorderLockedPreview() = RecorderPreview(Phase.Locked, dark = false)

@Preview @Composable private fun VoiceRecorderLockedDarkPreview() = RecorderPreview(Phase.Locked, dark = true)

@Preview @Composable private fun VoiceRecorderReviewPreview() = RecorderPreview(Phase.Review, dark = false)

@Preview @Composable private fun VoiceRecorderReviewDarkPreview() = RecorderPreview(Phase.Review, dark = true)
