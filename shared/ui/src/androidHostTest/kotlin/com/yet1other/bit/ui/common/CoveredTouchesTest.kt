package com.yet1other.bit.ui.common

import android.view.MotionEvent
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoveredTouchesTest {

    @Test
    fun onlyAWindowAtTheFingerCounts() {
        assertTrue(isObscured(MotionEvent.FLAG_WINDOW_IS_OBSCURED))
        assertTrue(isObscured(MotionEvent.FLAG_WINDOW_IS_OBSCURED or MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED))
        assertFalse(isObscured(MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED))
        assertFalse(isObscured(0))
    }
}
