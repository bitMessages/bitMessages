package com.yet1other.bit.wipe

import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.domain.wipe.WipeStep
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultWipeServiceTest {

    private val calls = mutableListOf<String>()
    private val marker = FakeMarker(calls)
    private val steps = FakeSteps(calls)
    private var wiped = 0

    private fun TestScope.service() = DefaultWipeService(marker, steps, backgroundScope) { calls += "afterWipe"; wiped++ }

    /** The hold and the erase run in backgroundScope, which advanceUntilIdle does not wait for. */
    private fun TestScope.finishHold() {
        advanceTimeBy(WipeService.HOLD_MILLIS + 1)
        runCurrent()
    }

    @Test
    fun a_full_hold_runs_every_step_in_order_then_hands_over_to_the_app() = runTest {
        val service = service()

        service.holdStarted()
        advanceTimeBy(WipeService.HOLD_MILLIS + 1)
        runCurrent()

        assertEquals(
            listOf(
                "marker.write", "stopRuntime", "eraseKeys", "eraseDatabase", "eraseFiles", "clearSystemTraces",
                "marker.delete", "afterWipe",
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
    fun a_failed_step_stops_the_wipe_keeps_the_marker_and_a_new_hold_runs_every_step_again() = runTest {
        steps.failing = "eraseDatabase"
        val service = service()

        service.holdStarted()
        finishHold()

        assertEquals(WipeState.Failed(WipeStep.Database), service.state.value)
        assertTrue(marker.present)
        assertEquals(0, wiped)
        assertFalse("eraseFiles" in calls)

        // A short press on the failed screen goes back to it, not to "Erase everything?".
        service.holdStarted()
        service.holdReleased()
        assertEquals(WipeState.Failed(WipeStep.Database), service.state.value)

        steps.failing = null
        calls.clear()
        service.holdStarted()
        finishHold()

        assertEquals("marker.write", calls.first())
        assertTrue("eraseKeys" in calls)
        assertEquals(1, wiped)
        assertFalse(marker.present)
    }

    @Test
    fun a_release_once_the_erase_has_started_does_not_stop_it() = runTest {
        steps.suspendOn = "eraseKeys"
        val service = service()

        service.holdStarted()
        advanceTimeBy(WipeService.HOLD_MILLIS + 1)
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
        steps.failing = "eraseKeys"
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
}

private class FakeMarker(private val calls: MutableList<String>) : WipeMarker {
    var present = false
    var failWrite = false

    override fun exists() = present

    override fun write() {
        calls += "marker.write"
        if (failWrite) error("disk full")
        present = true
    }

    override fun delete() {
        calls += "marker.delete"
        present = false
    }
}

private class FakeSteps(private val calls: MutableList<String>) : WipeSteps {
    var failing: String? = null
    var suspendOn: String? = null
    private val gate = kotlinx.coroutines.CompletableDeferred<Unit>()

    fun resume() {
        gate.complete(Unit)
    }

    private suspend fun step(name: String) {
        calls += name
        if (name == suspendOn) gate.await()
        if (name == failing) error("step failed")
    }

    override suspend fun stopRuntime() = step("stopRuntime")
    override suspend fun eraseKeys() = step("eraseKeys")
    override suspend fun eraseDatabase() = step("eraseDatabase")
    override suspend fun eraseFiles() = step("eraseFiles")
    override suspend fun clearSystemTraces() = step("clearSystemTraces")
}
