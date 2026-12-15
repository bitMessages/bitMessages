package com.yet1other.bit.feature.wipe

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.pause
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.domain.wipe.WipeStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class WipeComponentTest {

    private val service = FakeWipeService()
    private val outputs = mutableListOf<WipeComponent.Output>()
    private val lifecycle = LifecycleRegistry()

    private fun component() =
        DefaultWipeComponentFactory(service)(DefaultComponentContext(lifecycle)) { outputs += it }.also { lifecycle.resume() }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun the_screen_follows_the_service_and_passes_press_and_release_on() {
        val wipe = component()
        assertEquals(WipeComponent.Model(WipeComponent.State.Ready, WipeService.HOLD_MILLIS), wipe.model.value)

        wipe.onHoldStarted()
        service.state.value = WipeState.Holding(0.4f)
        assertEquals(WipeComponent.State.Holding(0.4f), wipe.model.value.state)

        wipe.onHoldReleased()
        assertEquals(listOf("start", "release"), service.calls)
        assertEquals(WipeComponent.State.Ready, wipe.model.value.state)
    }

    @Test
    fun a_failed_step_shows_the_error_frame() {
        val wipe = component()
        service.state.value = WipeState.Erasing(WipeStep.Keys)
        service.state.value = WipeState.Failed(WipeStep.Keys)
        assertEquals(WipeComponent.State.Failed, wipe.model.value.state)
        assertEquals(emptyList(), outputs)
    }

    @Test
    fun after_the_erase_the_screen_stays_erasing_and_reports_wiped_once() {
        val wipe = component()
        service.state.value = WipeState.Erasing(WipeStep.Database)
        service.state.value = WipeState.Done
        service.state.value = WipeState.Idle

        assertEquals(WipeComponent.State.Erasing, wipe.model.value.state)
        assertEquals(listOf<WipeComponent.Output>(WipeComponent.Output.Wiped), outputs)
    }

    @Test
    fun after_a_failed_step_the_screen_cannot_be_left_only_held_again() {
        // A resume at launch that failed opens the screen at Failed; the marker is still there.
        service.state.value = WipeState.Failed(WipeStep.Files)
        val wipe = component()
        assertEquals(false, wipe.model.value.canLeave)

        wipe.onCloseClicked()
        assertEquals(emptyList(), outputs)

        // A new hold from there: still no way out, and a Close does not end the hold either.
        wipe.onHoldStarted()
        service.state.value = WipeState.Holding(0.5f)
        assertEquals(false, wipe.model.value.canLeave)
        wipe.onCloseClicked()
        assertEquals(emptyList(), outputs)
        assertEquals(listOf("start"), service.calls)

        // Released early: back at the error frame. Once a hold finishes the wipe, the screen reports Wiped.
        wipe.onHoldReleased()
        service.state.value = WipeState.Failed(WipeStep.Files)
        assertEquals(WipeComponent.State.Failed, wipe.model.value.state)
        service.state.value = WipeState.Erasing(WipeStep.Files)
        service.state.value = WipeState.Idle
        assertEquals(listOf<WipeComponent.Output>(WipeComponent.Output.Wiped), outputs)
    }

    @Test
    fun close_releases_a_hold_and_is_ignored_while_erasing() {
        val wipe = component()
        service.state.value = WipeState.Holding(0.2f)
        wipe.onCloseClicked()
        assertEquals(listOf("release"), service.calls)
        assertEquals(listOf<WipeComponent.Output>(WipeComponent.Output.Close), outputs)

        service.state.value = WipeState.Erasing(WipeStep.Files)
        wipe.onCloseClicked()
        assertEquals(1, outputs.size)
    }

    @Test
    fun a_hold_ends_when_the_activity_pauses_for_a_rotation() {
        component()
        service.state.value = WipeState.Holding(0.3f)
        // A configuration change keeps the component (retainedComponent) and pauses it; it is not destroyed.
        lifecycle.pause()
        assertEquals(listOf("release"), service.calls)
        assertEquals(WipeState.Idle, service.state.value)

        // Back in the foreground nothing restarts the hold: the new view has to see a new press.
        lifecycle.resume()
        assertEquals(listOf("release"), service.calls)
    }

    @Test
    fun a_hold_ends_with_the_screen() {
        component()
        service.state.value = WipeState.Holding(0.5f)
        lifecycle.destroy()
        assertEquals(listOf("release"), service.calls)
    }
}

private class FakeWipeService : WipeService {
    override val state = MutableStateFlow<WipeState>(WipeState.Idle)
    val calls = mutableListOf<String>()

    override fun holdStarted() {
        calls += "start"
    }

    override fun holdReleased() {
        calls += "release"
        if (state.value is WipeState.Holding) state.value = WipeState.Idle
    }
}
