package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * The touch came through another app's window that lies over this one at the finger (Android: an overlay, a screen
 * dimmer). Never on iOS, which has no such windows.
 */
internal expect val PointerEvent.isThroughAnotherWindow: Boolean

/** Tests put a window over the screen with it. */
internal val LocalTouchCover = staticCompositionLocalOf<(PointerEvent) -> Boolean> { { it.isThroughAnotherWindow } }

/**
 * What `filterTouchesWhenObscured` is for a View, for one element: a touch through another app's window reaches no
 * gesture that stands after this modifier, and one under way is cancelled. [onRefused] says so to the user: a dimmer
 * covers the screen too, and a button that does nothing helps nobody.
 *
 * The touch is consumed before the gestures see it, so they need no code of their own, only to respect consumption (as
 * `detectTapGestures` and `awaitFirstDown` do). Keys and accessibility actions are no touches and pass.
 */
@Composable
internal fun Modifier.refuseCoveredTouches(onRefused: () -> Unit): Modifier {
    val isCovered by rememberUpdatedState(LocalTouchCover.current)
    val refused by rememberUpdatedState(onRefused)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.any { it.pressed || it.previousPressed } && isCovered(event)) {
                    event.changes.forEach { it.consume() }
                    refused()
                }
            }
        }
    }
}
