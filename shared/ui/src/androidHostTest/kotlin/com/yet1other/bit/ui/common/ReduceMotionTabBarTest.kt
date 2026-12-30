package com.yet1other.bit.ui.common

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.MonotonicFrameClock
import com.yet1other.bit.resources.ReducedMotionScheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield

/** PR #7 review, minor 6: under reduce motion the navigation does not slide and the tab fill still fades. */
class ReduceMotionTabBarTest {

    @Test
    fun reduce_motion_shows_and_hides_the_navigation_at_once() {
        assertIs<SnapSpec<Float>>(navigationShowSpec(reduceMotion = true))
        assertIs<SpringSpec<Float>>(navigationShowSpec(reduceMotion = false))
    }

    @Test
    fun reduce_motion_keeps_the_fill_fade_and_snaps_the_shape() = runTest {
        val clock = ManualFrameClock()
        val icon = TabIconAnimation(initialFill = 0f)
        icon.scale.snapTo(0.5f)

        val play =
            launch(clock) {
                icon.playSelect(TabIconMotion.Chats, AppMotion(reduceMotion = true, scheme = ReducedMotionScheme))
            }
        // Two frames into the 100 ms fade: the fill is on its way, the glyph already at rest.
        repeat(2) { clock.frame() }

        val fill = icon.fill.value
        assertTrue(fill > 0f && fill < 1f, "fill after 32 ms was $fill")
        assertEquals(1f, icon.scale.value)

        repeat(10) { clock.frame() }
        play.join()
        assertEquals(1f, icon.fill.value)
    }

    @Test
    fun without_reduce_motion_the_fill_is_not_snapped_either() = runTest {
        val clock = ManualFrameClock()
        val icon = TabIconAnimation(initialFill = 0f)

        val play =
            launch(clock) {
                icon.playSelect(
                    TabIconMotion.People,
                    AppMotion(reduceMotion = false, scheme = MotionScheme.expressive()),
                )
            }
        repeat(2) { clock.frame() }

        assertTrue(icon.fill.value < 1f)
        play.cancel()
    }

    /** A frame clock the test drives: each [frame] is 16 ms. */
    private class ManualFrameClock : MonotonicFrameClock {
        private var nanos = 0L
        private val waiting = mutableListOf<(Long) -> Unit>()

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
            kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                waiting += { time -> cont.resumeWith(runCatching { onFrame(time) }) }
            }

        suspend fun frame() {
            // Let the animations reach their next withFrameNanos before the frame is sent.
            repeat(3) { yield() }
            nanos += 16_000_000L
            val now = waiting.toList()
            waiting.clear()
            now.forEach { it(nanos) }
            repeat(3) { yield() }
        }
    }
}
