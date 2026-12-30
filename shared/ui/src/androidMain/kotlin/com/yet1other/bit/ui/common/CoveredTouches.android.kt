package com.yet1other.bit.ui.common

import android.view.MotionEvent
import androidx.compose.ui.input.pointer.PointerEvent

internal actual val PointerEvent.isThroughAnotherWindow: Boolean
    get() = motionEvent?.let { isObscured(it.flags) } == true

/**
 * As `View.filterTouchesWhenObscured`: only a window at the finger counts. FLAG_WINDOW_IS_PARTIALLY_OBSCURED, a window
 * anywhere else on the screen, does not: a chat bubble in a corner must not block an emergency.
 */
internal fun isObscured(flags: Int): Boolean = flags and MotionEvent.FLAG_WINDOW_IS_OBSCURED != 0
