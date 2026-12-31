package com.yet1other.bit.feature.wipe

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.lifecycle.doOnDestroy
import com.arkivanov.essenty.lifecycle.doOnPause
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.domain.wipe.WipeState
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * C11 over [WipeService], which times the hold and runs the erase; this screen only reports press and release. Once the
 * erase has started the screen stays at [WipeComponent.State.Erasing] until the app restarts (Android) or the new app
 * state replaces it (iOS), so it never falls back to "Erase everything?" after a wipe.
 *
 * At [WipeComponent.State.Failed] the screen cannot be closed either, by Close, Cancel or back: the wipe marker is
 * still there, so the next launch would finish the wipe with no hold and erase whatever was made in between, such as a
 * new identity onboarded after a Close (review of PR 13, finding 5). The way out is to hold again; a wipe that keeps
 * failing is retried at every launch.
 *
 * [eraseSaved] is C10's "Also erase Saved messages", only for the text ([WipeComponent.Model.keepsSaved]); null where
 * there is no app graph. A failed read counts as on, as in the wipe itself (ADR-052, rule 1).
 */
internal class DefaultWipeComponent(
    componentContext: ComponentContext,
    private val service: WipeService,
    eraseSaved: Flow<Boolean>?,
    private val onOutput: (WipeComponent.Output) -> Unit,
) : WipeComponent, ComponentContext by componentContext {

    /** The erase that runs, or comes next, was started by a hold this screen has seen. */
    private var held = service.state.value is WipeState.Holding

    private val mutableModel =
        MutableValue(
            WipeComponent.Model(
                state = state(service.state.value),
                holdMillis = WipeService.HOLD_MILLIS,
                asks = asks(service.state.value),
            ),
        )
    private var erased = false

    /** A step has failed and the marker is left: true from the first Failed on, also while a new hold runs. */
    private var unfinished = false

    override val model: Value<WipeComponent.Model> = mutableModel

    init {
        val scope = coroutineScope()
        scope.launch { service.state.collect(::onState) }
        if (eraseSaved != null) {
            scope.launch {
                eraseSaved
                    .catch { emit(true) }
                    .collect { erase ->
                        mutableModel.value = mutableModel.value.copy(keepsSaved = !erase)
                    }
            }
        }
        // Back is Close; while erasing or failed it is taken and ignored, so it cannot reach the screen underneath.
        backHandler.register(BackCallback(priority = BackCallback.PRIORITY_MAX) { onCloseClicked() })
        // A hold in progress ends with the screen (closed by the system back...) and when the app leaves the
        // foreground.
        // Android keeps this component across a rotation or a theme change, so it is not destroyed then, but the
        // Activity pauses: the view that saw the press is gone and the new one would never send the release
        // (review of PR 13, finding 4).
        lifecycle.doOnPause { releaseHold() }
        lifecycle.doOnDestroy { releaseHold() }
    }

    override fun onHoldStarted() = service.holdStarted()

    override fun onHoldReleased() = service.holdReleased()

    override fun onWindowFocusLost() {
        if (service.state.value is WipeState.CountingDown) service.countdownCancelled()
    }

    private fun releaseHold() {
        if (service.state.value is WipeState.Holding) service.holdReleased()
    }

    override fun onCloseClicked() {
        if (mutableModel.value.state == WipeComponent.State.Erasing || unfinished) return
        when (service.state.value) {
            is WipeState.Holding -> service.holdReleased()
            // Started on the title under this screen (ADR-039): "Close without erasing" holds for it too.
            is WipeState.CountingDown -> service.countdownCancelled()
            else -> Unit
        }
        onOutput(WipeComponent.Output.Close)
    }

    private fun onState(state: WipeState) {
        if (state is WipeState.Failed) unfinished = true
        when (state) {
            is WipeState.Holding -> held = true
            WipeState.Idle,
            is WipeState.CountingDown,
            is WipeState.Failed -> held = false
            is WipeState.Erasing,
            WipeState.Done -> Unit
        }
        val wasErasing = mutableModel.value.state == WipeComponent.State.Erasing
        if (wasErasing && (state == WipeState.Idle || state == WipeState.Done)) {
            if (!erased) {
                erased = true
                onOutput(WipeComponent.Output.Wiped)
            }
            return
        }
        mutableModel.value = mutableModel.value.copy(state = state(state), canLeave = !unfinished, asks = asks(state))
    }

    private fun asks(state: WipeState): Boolean = held || (state !is WipeState.Erasing && state != WipeState.Done)

    private fun state(state: WipeState): WipeComponent.State =
        when (state) {
            WipeState.Idle -> WipeComponent.State.Ready
            is WipeState.Holding -> WipeComponent.State.Holding(state.progress)
            is WipeState.CountingDown ->
                WipeComponent.State.CountingDown(state.secondsLeft, WipeService.COUNTDOWN_SECONDS)
            is WipeState.Erasing,
            WipeState.Done -> WipeComponent.State.Erasing
            is WipeState.Failed -> WipeComponent.State.Failed
        }
}

/** C11 without the app graph: a launch whose unfinished wipe failed again has none (`AppStart.WipeUnfinished`). */
fun wipeComponentFactory(service: WipeService): WipeComponent.Factory = WipeComponent.Factory { context, onOutput ->
    DefaultWipeComponent(context, service, eraseSaved = null, onOutput)
}

@Inject
internal class DefaultWipeComponentFactory(
    private val service: WipeService,
    private val saved: SavedMessagesRepository,
) : WipeComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (WipeComponent.Output) -> Unit): WipeComponent =
        DefaultWipeComponent(componentContext, service, saved.eraseOnWipe, onOutput)
}
