package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.yet1other.bit.ui.common.AppMotion
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.transformLatest

/**
 * The room under the composer, down to the window's edge: the navigation bar, the keyboard or a section (emoji,
 * attach), whichever is taller. All heights are in pixels from the window's bottom, so the navigation bar is in each of
 * them and is never added to another.
 */
@Stable
internal class BelowComposerState {
    /** The section's height, kept for the time after it closed while [awaitingKeyboard]. */
    var held by mutableIntStateOf(0)
        private set

    /** The section has closed for the keyboard, which is on its way: the room stays, so the composer does not drop. */
    var awaitingKeyboard by mutableStateOf(false)
        private set

    /** A section is on screen; still true while the composition runs in which it went away. */
    var open = false
        private set

    /** A section shows at [height]. */
    fun onOpen(height: Int) {
        open = true
        held = height
        awaitingKeyboard = false
    }

    fun onClosed() {
        open = false
    }

    /** Call before the section closes because the keyboard takes its place. Back closes it without this. */
    fun awaitKeyboard() {
        awaitingKeyboard = true
    }

    /** The room to lay out: the section's [open] height or what is held of it, but never less than the insets. */
    fun room(open: Int?, insets: Int): Int = maxOf(open ?: if (awaitingKeyboard) held else 0, insets)

    /** Waits until the keyboard has come up, then gives up what the keyboard does not cover. */
    suspend fun release(keyboard: () -> Int, motion: AppMotion) {
        keyboardSettled(snapshotFlow(keyboard), held)
        val covered = keyboard()
        if (covered < held) {
            animate(held.toFloat(), covered.toFloat(), animationSpec = motion.defaultSpatial()) { value, _ ->
                held = value.toInt()
            }
        }
        awaitingKeyboard = false
    }
}

/**
 * Returns when the keyboard, whose height is [heights], covers [wanted] or has stopped moving. A keyboard that never
 * comes (a hardware one is attached) counts as settled after [KEYBOARD_START_MILLIS].
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun keyboardSettled(heights: Flow<Int>, wanted: Int) {
    var first = true
    heights
        .transformLatest { height ->
            val wait = if (first) KEYBOARD_START_MILLIS else KEYBOARD_STILL_MILLIS
            first = false
            if (height < wanted) delay(wait)
            emit(Unit)
        }
        .first()
}

private const val KEYBOARD_START_MILLIS = 700L
private const val KEYBOARD_STILL_MILLIS = 150L

/**
 * The emoji section's height with the navigation bar in it: the [keyboard]'s, so neither jumps when one replaces the
 * other, but at least [min] and at most half of [window], which leaves the messages some room in landscape. [default]
 * until a keyboard has shown (0). [min] and [default] are without the [navigation] bar.
 */
internal fun emojiPanelHeight(keyboard: Int, navigation: Int, window: Int, min: Int, default: Int): Int {
    val wanted = if (keyboard > navigation) maxOf(keyboard, min + navigation) else default + navigation
    return minOf(wanted, window / 2)
}

/**
 * The height the keyboard last rested at in this window size, in pixels from the bottom; 0 until it has shown. It is
 * collected, not read in composition, so the keyboard's animation recomposes nothing; a rotation starts over.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Composable
private fun rememberKeyboardHeight(window: Int): Int {
    var last by rememberSaveable(window) { mutableIntStateOf(0) }
    val ime = WindowInsets.ime
    val navigation = WindowInsets.navigationBars
    val density = LocalDensity.current
    LaunchedEffect(window, ime, navigation, density) {
        snapshotFlow { ime.getBottom(density) }
            .mapLatest { height ->
                delay(KEYBOARD_STILL_MILLIS)
                height
            }
            .collect { if (it > navigation.getBottom(density)) last = it }
    }
    return last
}

/**
 * Lays out [panel] (the emoji or the attach section, null while closed) in the room of [state]. The insets are read
 * while measuring, so the keyboard's animation only lays this out again. The section's colour fills the room behind the
 * navigation bar and, while it waits for the keyboard, behind the keyboard.
 */
@Composable
internal fun BelowComposer(
    state: BelowComposerState,
    motion: AppMotion,
    panel: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize.height
    val safe = WindowInsets.safeDrawing
    val ime = WindowInsets.ime
    val open = panel != null
    val height =
        emojiPanelHeight(
            keyboard = rememberKeyboardHeight(window),
            navigation = WindowInsets.navigationBars.getBottom(density),
            window = window,
            min = with(density) { 240.dp.roundToPx() },
            default = with(density) { EmojiPanelDefaultHeight.roundToPx() },
        )
    SideEffect { if (open) state.onOpen(height) else state.onClosed() }
    LaunchedEffect(state, state.awaitingKeyboard) {
        if (state.awaitingKeyboard) state.release({ ime.getBottom(density) }, motion)
    }
    val color = MaterialTheme.colorScheme.surfaceContainerLow
    Box(
        modifier
            .fillMaxWidth()
            .then(if (open || state.awaitingKeyboard) Modifier.background(color) else Modifier)
            .layout { measurable, constraints ->
                val room = state.room(open = height.takeIf { open }, insets = safe.getBottom(this))
                val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, room))
                layout(placeable.width, room) { placeable.place(0, 0) }
            },
    ) {
        panel?.invoke()
    }
}
