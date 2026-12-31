package com.yet1other.bit.service

import com.yet1other.bit.service.MeshSystemStart.Result
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** The service of a start by the system, from its arrival in the foreground to the answer. */
@OptIn(ExperimentalCoroutinesApi::class)
class MeshUndecidedStartTest {
    private var starts = 0
    private var kept = 0
    private var stopped = 0
    private var wiping = false
    private var result = Result.Go
    private val controller = MeshServiceController(start = { starts++ }, stop = {})

    private fun TestScope.undecided(
        decide: suspend () -> Result = {
            delay(1_000)
            result
        },
    ) = MeshUndecidedStart(this, controller, decide, wiping = { wiping })

    private fun MeshUndecidedStart.arrive() = arrived(keep = { kept++ }, stop = { stopped++ })

    @Test
    fun aLaunchOfHalfAMinuteStillEndsInGo() = runTest {
        val start =
            MeshSystemStart(
                unlocked = { true },
                appReady = {
                    delay(30_000)
                    true
                },
                wiping = { false },
                permitted = { true },
                meshOn = { true },
                backgroundMesh = flowOf(true),
                identityReady = { true },
                meshRunning = { true },
            )

        undecided(start::decide).arrive()
        advanceUntilIdle()

        assertEquals(30_000, currentTime)
        assertEquals(1, kept)
        assertEquals(0, stopped)
        assertTrue(controller.wanted)
    }

    @Test
    fun everyRefusalStopsTheService() = runTest {
        val undecided = undecided()
        val refusals = Result.entries - Result.Go

        refusals.forEach {
            result = it
            undecided.arrive()
            advanceUntilIdle()
        }

        assertEquals(refusals.size, stopped)
        assertEquals(0, kept)
        assertFalse(controller.wanted)
    }

    @Test
    fun aWipeStopsTheWaitingServiceAtOnce() = runTest {
        val undecided = undecided()
        undecided.arrive()
        advanceTimeBy(100)

        wiping = true
        undecided.abandon()

        assertEquals(1, stopped)
        advanceUntilIdle()
        assertEquals(1, stopped)
        assertEquals(0, kept)
        assertFalse(controller.wanted)
    }

    @Test
    fun aServiceThatArrivesDuringAWipeStopsWithoutAsking() = runTest {
        wiping = true

        undecided { error("not asked") }.arrive()

        assertEquals(1, stopped)
    }

    @Test
    fun theAppOpenedMeanwhileKeepsOneServiceOverARefusal() = runTest {
        result = Result.TimedOut
        undecided().arrive()
        controller.update(meshRunning = true, inForeground = true, permitted = true)
        advanceUntilIdle()

        assertEquals(1, starts)
        assertEquals(0, stopped)
        assertTrue(controller.wanted)
    }

    @Test
    fun theAppOpenedMeanwhileAndGoStillIsOneService() = runTest {
        undecided().arrive()
        controller.update(meshRunning = true, inForeground = true, permitted = true)
        advanceUntilIdle()
        controller.update(meshRunning = true, inForeground = true, permitted = true)

        assertEquals(1, starts)
        assertEquals(1, kept)
        assertEquals(0, stopped)
    }

    @Test
    fun aStartTheSystemRefusesEndsQuietlyAndTheAppStartsItLater() = runTest {
        val undecided = undecided()

        assertFalse(undecided.request { throw IllegalStateException("not allowed") })
        assertFalse(undecided.request { throw SecurityException("no permission") })

        assertFalse(controller.wanted)
        controller.update(meshRunning = true, inForeground = true, permitted = true)
        assertEquals(1, starts)
    }
}
