package com.yet1other.bit.feature.wipe

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.pause
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.domain.wipe.WipeStep
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class WipeComponentTest {

    private val service = FakeWipeService()
    private val saved = FakeSavedMessages()
    private val outputs = mutableListOf<WipeComponent.Output>()
    private val lifecycle = LifecycleRegistry()

    private fun component() =
        DefaultWipeComponentFactory(service, saved)(DefaultComponentContext(lifecycle)) { outputs += it }
            .also { lifecycle.resume() }

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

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

    /** ADR-039: opened over the countdown of the title, the countdown wins, is seen here and can be stopped here. */
    @Test
    fun a_countdown_under_the_screen_is_shown_and_closing_stops_it() {
        service.state.value = WipeState.CountingDown(4)
        val wipe = component()
        assertEquals(WipeComponent.State.CountingDown(secondsLeft = 4, seconds = 5), wipe.model.value.state)

        service.state.value = WipeState.CountingDown(3)
        assertEquals(WipeComponent.State.CountingDown(secondsLeft = 3, seconds = 5), wipe.model.value.state)

        wipe.onCloseClicked()
        assertEquals(listOf("cancel"), service.calls)
        assertEquals(listOf<WipeComponent.Output>(WipeComponent.Output.Close), outputs)
    }

    /** The list with the title is not on the screen under this one. */
    @Test
    fun a_lost_focus_stops_the_countdown_and_nothing_else() {
        val wipe = component()
        service.state.value = WipeState.Holding(0.5f)
        wipe.onWindowFocusLost()
        assertEquals(emptyList(), service.calls)

        service.state.value = WipeState.CountingDown(4)
        wipe.onWindowFocusLost()
        assertEquals(listOf("cancel"), service.calls)
        assertEquals(WipeComponent.State.Ready, wipe.model.value.state)
        assertEquals(emptyList(), outputs)
    }

    @Test
    fun the_ready_frame_says_saved_messages_stay_while_the_switch_is_off() {
        val wipe = component()
        assertEquals(false, wipe.model.value.keepsSaved)

        saved.erase.value = false
        assertEquals(true, wipe.model.value.keepsSaved)

        // The hold and the frames go on as before; the choice stays with them.
        service.state.value = WipeState.Holding(0.5f)
        assertEquals(WipeComponent.State.Holding(0.5f), wipe.model.value.state)
        assertEquals(true, wipe.model.value.keepsSaved)

        saved.erase.value = true
        assertEquals(false, wipe.model.value.keepsSaved)
    }

    @Test
    fun a_choice_that_cannot_be_read_counts_as_erase() {
        saved.reads = flow { throw IllegalStateException("unreadable") }
        val wipe = component()
        assertEquals(false, wipe.model.value.keepsSaved)
        assertEquals(WipeComponent.State.Ready, wipe.model.value.state)
    }

    @Test
    fun without_the_app_graph_the_screen_does_not_say_anything_is_kept() {
        val wipe = wipeComponentFactory(service)(DefaultComponentContext(lifecycle)) { outputs += it }
        lifecycle.resume()
        assertEquals(false, wipe.model.value.keepsSaved)
    }

    /** The title of Chats ran out: the root opens the screen only then. */
    @Test
    fun an_erase_after_the_countdown_does_not_ask() {
        service.state.value = WipeState.Erasing(WipeStep.Keys)
        val wipe = component()
        assertEquals(false, wipe.model.value.asks)

        service.state.value = WipeState.Done
        service.state.value = WipeState.Idle
        assertEquals(false, wipe.model.value.asks)
        assertEquals(WipeComponent.State.Erasing, wipe.model.value.state)
    }

    @Test
    fun a_countdown_that_runs_out_over_the_screen_does_not_ask_either() {
        service.state.value = WipeState.CountingDown(1)
        val wipe = component()
        assertEquals(true, wipe.model.value.asks)

        service.state.value = WipeState.Erasing(WipeStep.Keys)
        assertEquals(false, wipe.model.value.asks)
    }

    @Test
    fun a_hold_keeps_its_frames_while_it_erases_also_the_second_one() {
        val wipe = component()
        service.state.value = WipeState.Holding(0.9f)
        service.state.value = WipeState.Erasing(WipeStep.Keys)
        assertEquals(true, wipe.model.value.asks)

        service.state.value = WipeState.Failed(WipeStep.Keys)
        assertEquals(true, wipe.model.value.asks)
        service.state.value = WipeState.Holding(0.9f)
        service.state.value = WipeState.Erasing(WipeStep.Keys)
        service.state.value = WipeState.Done
        assertEquals(true, wipe.model.value.asks)
    }

    @Test
    fun a_failed_step_after_the_countdown_shows_the_error_frame_with_its_button() {
        service.state.value = WipeState.Erasing(WipeStep.Keys)
        val wipe = component()
        service.state.value = WipeState.Failed(WipeStep.Keys)
        assertEquals(true, wipe.model.value.asks)
        assertEquals(WipeComponent.State.Failed, wipe.model.value.state)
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

    override fun countdownStarted() = error("only the title of Chats starts it")

    override fun countdownCancelled() {
        calls += "cancel"
        if (state.value is WipeState.CountingDown) state.value = WipeState.Idle
    }
}

private class FakeSavedMessages : SavedMessagesRepository {
    val erase = MutableStateFlow(true)
    var reads: Flow<Boolean> = erase

    override suspend fun chat(): ChatId = error("not used")

    override val summary: Flow<SavedSummary> = emptyFlow()

    override suspend fun save(items: List<SavedItem>): Boolean = true

    override val eraseOnWipe: Flow<Boolean>
        get() = reads

    override suspend fun setEraseOnWipe(erase: Boolean) {
        this.erase.value = erase
    }
}
