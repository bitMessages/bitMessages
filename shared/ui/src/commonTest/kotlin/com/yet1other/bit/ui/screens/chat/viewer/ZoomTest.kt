package com.yet1other.bit.ui.screens.chat.viewer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals

/** A 4:3 photo on a screen of 400 x 800: 400 x 300 as large as it fits. */
class ZoomTest {

    private val zoom = Zoom(Size(400f, 800f), Size(1280f, 960f))

    @Test
    fun thePointUnderTheFingersStaysThere() {
        zoom.change(at = Offset(100f, 400f), pan = Offset.Zero, by = 2f)

        assertEquals(2f to Offset(100f, 0f), zoom.scale to zoom.offset)
    }

    @Test
    fun itDoesNotLeaveTheEdgesAndStaysInTheMiddleWhereItIsSmaller() {
        zoom.change(at = Offset(200f, 400f), pan = Offset(900f, 900f), by = 2f)
        assertEquals(Offset(200f, 0f), zoom.offset, "600 high on a screen of 800")

        zoom.change(at = Offset(200f, 400f), pan = Offset(0f, 900f), by = 2f)
        assertEquals(Offset(400f, 200f), zoom.offset)
    }

    @Test
    fun itStopsAtTheLargestAndTheSmallest() {
        zoom.change(at = Offset(200f, 400f), pan = Offset.Zero, by = 100f)
        assertEquals(Zoom.MAX_SCALE, zoom.scale)

        zoom.change(at = Offset(10f, 10f), pan = Offset(50f, 0f), by = 0.001f)
        assertEquals(1f to Offset.Zero, zoom.scale to zoom.offset)
    }

    @Test
    fun aSecondDoubleTapPutsItBack() {
        zoom.onDoubleTap(Offset(0f, 400f))
        assertEquals(Zoom.DOUBLE_TAP_SCALE to Offset(300f, 0f), zoom.scale to zoom.offset)

        zoom.onDoubleTap(Offset(0f, 400f))
        assertEquals(1f to Offset.Zero, zoom.scale to zoom.offset)
    }
}
