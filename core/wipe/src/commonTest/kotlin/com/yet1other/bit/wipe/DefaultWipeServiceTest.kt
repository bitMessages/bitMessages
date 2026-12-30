package com.yet1other.bit.wipe

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.domain.wipe.WipeStep
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultWipeServiceTest {

    private val calls = mutableListOf<String>()
    private val marker = FakeMarker(calls)
    private val steps = FakeSteps(calls)
    private var wiped = 0

    /** How far the clock is ahead of the timers: a main thread that was busy for that long. */
    private var stalled = 0L

    private fun TestScope.service() =
        DefaultWipeService(marker, steps, backgroundScope, clock()) {
            calls += "afterWipe"
            wiped++
        }

    private fun TestScope.clock() = MonotonicClock { testScheduler.currentTime + stalled }

    private fun TestScope.lateService(late: Long) =
        DefaultWipeService(
            marker,
            steps,
            backgroundScope + LateTimers(late, StandardTestDispatcher(testScheduler)),
            clock(),
        ) {
            wiped++
        }

    /** The hold and the erase run in backgroundScope, which advanceUntilIdle does not wait for. */
    private fun TestScope.finishHold() {
        advanceTimeBy(WipeService.HOLD_MILLIS + SETTLE + 1)
        runCurrent()
    }

    @Test
    fun a_full_hold_runs_every_step_in_order_then_hands_over_to_the_app() = runTest {
        val service = service()

        service.holdStarted()
        advanceTimeBy(WipeService.HOLD_MILLIS + SETTLE + 1)
        runCurrent()

        assertEquals(
            listOf(
                "marker.write",
                "stopRuntime",
                "eraseKeys",
                "eraseDatabase",
                "eraseFiles",
                "clearSystemTraces",
                "marker.delete",
                "afterWipe",
            ),
            calls,
        )
        assertEquals(1, wiped)
        assertFalse(marker.present)
        assertEquals(WipeState.Idle, service.state.value)
    }

    @Test
    fun the_hold_reports_progress_and_nothing_is_erased_before_it_completes() = runTest {
        val service = service()

        service.holdStarted()
        runCurrent()
        assertEquals(WipeState.Holding(0f), service.state.value)
        advanceTimeBy(WipeService.HOLD_MILLIS / 2 + 1)
        runCurrent()

        val holding = service.state.value as WipeState.Holding
        assertEquals(0.5f, holding.progress)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun a_release_before_three_seconds_erases_nothing() = runTest {
        val service = service()

        service.holdStarted()
        advanceTimeBy(WipeService.HOLD_MILLIS - DefaultWipeService.TICK_MILLIS)
        service.holdReleased()
        finishHold()

        assertEquals(WipeState.Idle, service.state.value)
        assertTrue(calls.isEmpty())
        assertEquals(0, wiped)
    }

    @Test
    fun the_hold_erases_at_three_seconds_and_never_earlier() = runTest {
        val service = service()

        service.holdStarted()
        advanceTimeBy(WipeService.HOLD_MILLIS)
        assertTrue(calls.isEmpty(), "before 3 s")
        assertTrue(service.state.value is WipeState.Holding)
        advanceTimeBy(SETTLE + 1)

        assertEquals(1, wiped)
    }

    /** A loaded phone: every timer comes 70 ms late, so 60 ticks would take 7.2 s. */
    @Test
    fun late_ticks_do_not_make_the_hold_longer_and_the_ring_never_goes_back() = runTest {
        val late = 70L
        val service = lateService(late)
        val shown = mutableListOf<Float>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            service.state.collect { if (it is WipeState.Holding) shown += it.progress }
        }

        service.holdStarted()
        advanceTimeBy(WipeService.HOLD_MILLIS)
        assertTrue(calls.isEmpty(), "before 3 s")
        // The tick over the end is late once, and so is each of the rounds that let input in.
        advanceTimeBy(late + DefaultWipeService.SETTLE_ROUNDS * (SETTLE + late) + 1)

        assertEquals(1, wiped)
        assertTrue(shown.size > 10, "the ring moved: $shown")
        assertEquals(shown.sorted(), shown)
        assertTrue(shown.all { it in 0f..1f })
    }

    @Test
    fun one_long_stall_over_the_end_erases_right_after_it() = runTest {
        val service = service()

        service.holdStarted()
        advanceTimeBy(2_001L)
        stalled = 4_000L
        advanceTimeBy(DefaultWipeService.TICK_MILLIS + SETTLE + 1)

        assertEquals(1, wiped)
    }

    /** The main thread is busy from 2 s to 6 s, the finger lifts meanwhile, and the timer gets its turn first. */
    @Test
    fun a_release_during_a_stall_over_the_end_wins_when_the_timer_comes_first() = runTest {
        val service = service()

        service.holdStarted()
        advanceTimeBy(2_001L)
        stalled = 4_000L
        advanceTimeBy(DefaultWipeService.TICK_MILLIS)
        assertTrue(calls.isEmpty(), "the timer saw the end and waits for the input")
        assertTrue((service.state.value as WipeState.Holding).progress < 1f, "the ring is not full yet")
        service.holdReleased()
        finishHold()

        assertEquals(WipeState.Idle, service.state.value)
        assertTrue(calls.isEmpty())
    }

    /** The main thread is busy again right after the end: the release still waits behind the second stall. */
    @Test
    fun a_release_behind_a_second_stall_wins_too() = runTest {
        val service = service()

        service.holdStarted()
        advanceTimeBy(2_001L)
        stalled = 4_000L
        advanceTimeBy(DefaultWipeService.TICK_MILLIS)
        stalled = 5_000L
        advanceTimeBy(SETTLE)
        assertTrue(calls.isEmpty())
        service.holdReleased()
        finishHold()

        assertEquals(WipeState.Idle, service.state.value)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun a_failed_step_keeps_the_marker_and_a_new_hold_runs_every_step_again() = runTest {
        steps.failing = setOf("eraseDatabase")
        val service = service()

        service.holdStarted()
        finishHold()

        assertEquals(WipeState.Failed(WipeStep.Database), service.state.value)
        assertTrue(marker.present)
        assertEquals(0, wiped)
        assertEquals(listOf("marker.write") + STEPS, calls, "the others ran, and the marker was not deleted")

        // A short press on the failed screen goes back to it, not to "Erase everything?".
        service.holdStarted()
        service.holdReleased()
        assertEquals(WipeState.Failed(WipeStep.Database), service.state.value)

        steps.failing = emptySet()
        calls.clear()
        service.holdStarted()
        finishHold()

        assertEquals("marker.write", calls.first())
        assertTrue("eraseKeys" in calls)
        assertEquals(1, wiped)
        assertFalse(marker.present)
    }

    @Test
    fun each_step_may_fail_and_the_others_still_run() = runTest {
        val troubles =
            listOf(
                IllegalStateException("refused"),
                CancellationException("sealed"),
                Error("a library that does not load"),
            )
        val names =
            STEPS.zip(
                listOf(WipeStep.StopRuntime, WipeStep.Keys, WipeStep.Database, WipeStep.Files, WipeStep.SystemTraces),
            )
        for ((name, step) in names) for (trouble in troubles) {
            calls.clear()
            marker.present = true
            steps.failing = setOf(name)
            steps.trouble = trouble
            val service = service()

            assertFalse(service.resumeIfMarked(), name)

            assertEquals(listOf("marker.write") + STEPS, calls, name)
            assertEquals(WipeState.Failed(step), service.state.value)
            assertTrue(marker.present, name)

            steps.failing = emptySet()
            assertTrue(service.resumeIfMarked(), name)
            assertFalse(marker.present, name)
        }
    }

    @Test
    fun the_screen_names_the_first_step_that_failed() = runTest {
        marker.present = true
        steps.failing = setOf("eraseKeys", "eraseFiles", "clearSystemTraces")
        val service = service()

        assertFalse(service.resumeIfMarked())

        assertEquals(WipeState.Failed(WipeStep.Keys), service.state.value)
        assertEquals(listOf("marker.write") + STEPS, calls)
    }

    /** A full disk, over a wipe that a kill interrupted: the marker is there and does its work. */
    @Test
    fun a_marker_that_is_there_and_cannot_be_written_again_does_not_stop_the_wipe() = runTest {
        marker.present = true
        marker.failWrite = true
        val service = service()

        assertTrue(service.resumeIfMarked())

        assertEquals(listOf("marker.write") + STEPS + "marker.delete", calls)
    }

    @Test
    fun a_marker_that_was_not_written_whole_and_cannot_be_written_again_erases_nothing() = runTest {
        marker.present = true
        marker.earlier = null
        marker.failWrite = true
        val service = service()

        assertFalse(service.resumeIfMarked())

        assertEquals(WipeState.Failed(WipeStep.Marker), service.state.value)
        assertEquals(listOf("marker.write"), calls)
    }

    /**
     * What is left of an earlier wipe is known only at the start of this one, so the marker carries it to every later
     * try.
     */
    @Test
    fun the_marker_remembers_what_the_start_could_not_clear() = runTest {
        for (left in listOf(true, false)) {
            marker.present = false
            steps.earlierLeft = left
            steps.failing = setOf("eraseFiles")
            val service = service()
            service.holdStarted()
            finishHold()
            assertEquals(WipeState.Failed(WipeStep.Files), service.state.value)
            assertEquals(left, marker.earlier)

            steps.earlierLeft = !left
            assertFalse(service.resumeIfMarked())
            assertEquals(left, marker.earlier, "a new try is not a new start")
        }
        marker.earlier = null
        assertFalse(service().resumeIfMarked())
        assertEquals(true, marker.earlier, "not known: it may be there")
    }

    @Test
    fun a_marker_that_cannot_be_deleted_fails_the_last_step() = runTest {
        marker.present = true
        marker.failDelete = true
        val service = service()

        assertFalse(service.resumeIfMarked())
        assertEquals(WipeState.Failed(WipeStep.Finish), service.state.value)
    }

    @Test
    fun a_release_once_the_erase_has_started_does_not_stop_it() = runTest {
        steps.suspendOn = "eraseKeys"
        val service = service()

        service.holdStarted()
        advanceTimeBy(WipeService.HOLD_MILLIS + SETTLE + 1)
        runCurrent()
        assertEquals(WipeState.Erasing(WipeStep.Keys), service.state.value)

        service.holdReleased()
        service.holdStarted()
        assertEquals(WipeState.Erasing(WipeStep.Keys), service.state.value)

        steps.resume()
        runCurrent()
        assertEquals(1, wiped)
    }

    @Test
    fun resume_at_launch_does_nothing_without_a_marker() = runTest {
        val service = service()

        assertFalse(service.resumeIfMarked())
        assertTrue(calls.isEmpty())
        assertEquals(WipeState.Idle, service.state.value)
    }

    @Test
    fun resume_at_launch_finishes_an_interrupted_wipe_without_handing_over() = runTest {
        marker.present = true
        val service = service()

        assertTrue(service.resumeIfMarked())

        assertTrue("eraseKeys" in calls && "eraseDatabase" in calls)
        assertFalse(marker.present)
        // The app is still starting: it opens C1 itself, so there is nothing to restart.
        assertEquals(0, wiped)
        assertEquals(WipeState.Idle, service.state.value)
    }

    @Test
    fun a_resume_that_fails_leaves_the_failed_state_for_the_wipe_screen() = runTest {
        marker.present = true
        steps.failing = setOf("eraseKeys")
        val service = service()

        assertFalse(service.resumeIfMarked())

        assertEquals(WipeState.Failed(WipeStep.Keys), service.state.value)
        assertTrue(marker.present)
    }

    @Test
    fun a_marker_that_cannot_be_written_erases_nothing() = runTest {
        marker.failWrite = true
        val service = service()

        service.holdStarted()
        finishHold()

        assertEquals(WipeState.Failed(WipeStep.Marker), service.state.value)
        assertEquals(listOf("marker.write"), calls)
    }

    /** Up to the last moment before zero: the fifth second is all but over. */
    private fun TestScope.almostFinishCountdown() {
        advanceTimeBy(COUNTDOWN_MILLIS)
    }

    private fun TestScope.finishCountdown() {
        advanceTimeBy(COUNTDOWN_MILLIS + SETTLE + 1)
        runCurrent()
    }

    @Test
    fun a_countdown_shows_each_second_and_erases_once_at_zero() = runTest {
        val service = service()

        service.countdownStarted()
        for (left in 5 downTo 1) {
            assertEquals(WipeState.CountingDown(left), service.state.value)
            assertTrue(calls.isEmpty())
            advanceTimeBy(1_000L)
            if (left > 1) runCurrent()
        }
        assertTrue(calls.isEmpty(), "the fifth second is not over")
        advanceTimeBy(SETTLE + 1)

        assertEquals(
            listOf(
                "marker.write",
                "stopRuntime",
                "eraseKeys",
                "eraseDatabase",
                "eraseFiles",
                "clearSystemTraces",
                "marker.delete",
                "afterWipe",
            ),
            calls,
        )
        assertEquals(WipeState.Idle, service.state.value)

        finishCountdown()
        assertEquals(1, wiped, "zero erases once")
    }

    @Test
    fun a_cancelled_countdown_erases_nothing_and_does_not_go_on() = runTest {
        val service = service()

        service.countdownStarted()
        advanceTimeBy(2_500L)
        service.countdownCancelled()
        assertEquals(WipeState.Idle, service.state.value)

        finishCountdown()
        assertTrue(calls.isEmpty())
        assertEquals(WipeState.Idle, service.state.value)
    }

    /** The last tick is due and queued, and the cancel comes first: the queued tick must not erase. */
    @Test
    fun a_cancel_at_the_last_tick_erases_nothing() = runTest {
        val service = service()

        service.countdownStarted()
        almostFinishCountdown()
        assertEquals(WipeState.CountingDown(1), service.state.value)
        service.countdownCancelled()

        finishCountdown()
        assertTrue(calls.isEmpty())
        assertEquals(WipeState.Idle, service.state.value)
    }

    /** Seconds counted one after another would drift by 70 ms each. */
    @Test
    fun late_ticks_do_not_make_the_countdown_longer() = runTest {
        val late = 70L
        val service = lateService(late)

        service.countdownStarted()
        advanceTimeBy(COUNTDOWN_MILLIS)
        assertTrue(calls.isEmpty(), "before 5 s")
        assertEquals(WipeState.CountingDown(1), service.state.value)
        advanceTimeBy(late + DefaultWipeService.SETTLE_ROUNDS * (SETTLE + late) + 1)

        assertEquals(1, wiped)
    }

    @Test
    fun a_cancel_during_a_stall_over_zero_wins_when_the_timer_comes_first() = runTest {
        val service = service()

        service.countdownStarted()
        advanceTimeBy(4_001L)
        stalled = 3_000L
        advanceTimeBy(1_000L)
        assertEquals(WipeState.CountingDown(1), service.state.value)
        assertTrue(calls.isEmpty())
        service.countdownCancelled()
        finishCountdown()

        assertTrue(calls.isEmpty())
        assertEquals(WipeState.Idle, service.state.value)
    }

    @Test
    fun a_second_long_press_does_not_start_the_countdown_over() = runTest {
        val service = service()

        service.countdownStarted()
        advanceTimeBy(3_001L)
        assertEquals(WipeState.CountingDown(2), service.state.value)
        service.countdownStarted()
        assertEquals(WipeState.CountingDown(2), service.state.value)

        advanceTimeBy(2_000L + SETTLE)
        runCurrent()
        assertEquals(1, wiped)
        finishCountdown()
        assertEquals(1, wiped, "the second press left no countdown behind")
    }

    @Test
    fun a_new_countdown_after_a_cancel_has_all_its_seconds() = runTest {
        val service = service()

        service.countdownStarted()
        advanceTimeBy(4_500L)
        service.countdownCancelled()
        service.countdownStarted()

        assertEquals(WipeState.CountingDown(WipeService.COUNTDOWN_SECONDS), service.state.value)
        almostFinishCountdown()
        assertTrue(calls.isEmpty())
        advanceTimeBy(SETTLE + 1)
        assertEquals(1, wiped)
    }

    @Test
    fun the_hold_is_ignored_while_the_countdown_runs_and_its_release_stops_nothing() = runTest {
        val service = service()

        service.countdownStarted()
        service.holdStarted()
        service.holdReleased()
        assertEquals(WipeState.CountingDown(5), service.state.value)

        finishHold()
        assertTrue(calls.isEmpty(), "the hold must not run beside the countdown")
        service.countdownCancelled()
        finishCountdown()
        assertTrue(calls.isEmpty())
    }

    @Test
    fun the_countdown_is_ignored_while_the_hold_runs_and_its_cancel_stops_nothing() = runTest {
        val service = service()

        service.holdStarted()
        service.countdownStarted()
        service.countdownCancelled()
        assertEquals(WipeState.Holding(0f), service.state.value)

        service.holdReleased()
        finishCountdown()
        assertTrue(calls.isEmpty())
    }

    @Test
    fun a_cancel_once_the_erase_has_started_does_not_stop_it() = runTest {
        steps.suspendOn = "eraseKeys"
        val service = service()

        service.countdownStarted()
        finishCountdown()
        assertEquals(WipeState.Erasing(WipeStep.Keys), service.state.value)

        service.countdownCancelled()
        service.countdownStarted()
        assertEquals(WipeState.Erasing(WipeStep.Keys), service.state.value)

        steps.resume()
        runCurrent()
        assertEquals(1, wiped)
    }

    @Test
    fun a_countdown_whose_wipe_fails_leaves_the_failed_state_and_only_a_hold_tries_again() = runTest {
        steps.failing = setOf("eraseDatabase")
        val service = service()

        service.countdownStarted()
        finishCountdown()
        assertEquals(WipeState.Failed(WipeStep.Database), service.state.value)
        assertTrue(marker.present)

        service.countdownStarted()
        assertEquals(WipeState.Failed(WipeStep.Database), service.state.value)

        steps.failing = emptySet()
        service.holdStarted()
        finishHold()
        assertEquals(1, wiped)
    }
}

/** Each timer comes [late] ms after its time, as on a phone whose main thread is loaded. */
@OptIn(InternalCoroutinesApi::class)
private class LateTimers(private val late: Long, private val real: CoroutineDispatcher) : CoroutineDispatcher(), Delay {
    override fun dispatch(context: CoroutineContext, block: Runnable) = real.dispatch(context, block)

    override fun scheduleResumeAfterDelay(timeMillis: Long, continuation: CancellableContinuation<Unit>) =
        (real as Delay).scheduleResumeAfterDelay(timeMillis + late, continuation)
}

private val STEPS = listOf("stopRuntime", "eraseKeys", "eraseDatabase", "eraseFiles", "clearSystemTraces")
private const val SETTLE = DefaultWipeService.SETTLE_MILLIS
private const val COUNTDOWN_MILLIS = WipeService.COUNTDOWN_SECONDS * 1_000L

private class FakeMarker(private val calls: MutableList<String>) : WipeMarker {
    var present = false
    var failWrite = false
    var failDelete = false

    /** As on the disk: null for one that was not written whole. */
    var earlier: Boolean? = false

    override fun exists() = present

    override fun earlierLeft() = earlier.takeIf { present }

    override fun write(earlierLeft: Boolean) {
        calls += "marker.write"
        if (failWrite) error("disk full")
        present = true
        earlier = earlierLeft
    }

    override fun delete() {
        calls += "marker.delete"
        if (failDelete) error("not deleted")
        present = false
    }
}

private class FakeSteps(private val calls: MutableList<String>) : WipeSteps {
    var failing = emptySet<String>()
    var trouble: Throwable = IllegalStateException("step failed")
    var suspendOn: String? = null
    var earlierLeft = false
    private val gate = kotlinx.coroutines.CompletableDeferred<Unit>()

    fun resume() {
        gate.complete(Unit)
    }

    private suspend fun step(name: String) {
        calls += name
        if (name == suspendOn) gate.await()
        if (name in failing) throw trouble
    }

    override suspend fun begin() = earlierLeft

    override suspend fun stopRuntime() = step("stopRuntime")

    override suspend fun eraseKeys() = step("eraseKeys")

    override suspend fun eraseDatabase() = step("eraseDatabase")

    override suspend fun eraseFiles() = step("eraseFiles")

    override suspend fun clearSystemTraces() = step("clearSystemTraces")
}
