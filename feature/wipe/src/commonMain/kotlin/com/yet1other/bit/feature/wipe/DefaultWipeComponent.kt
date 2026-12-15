package com.yet1other.bit.feature.wipe

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.lifecycle.doOnDestroy
import com.arkivanov.essenty.lifecycle.doOnPause
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.domain.wipe.WipeState
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

/**
 * C11 over [WipeService], which times the hold and runs the erase; this screen only reports press and release. Once
 * the erase has started the screen stays at [WipeComponent.State.Erasing] until the app restarts (Android) or the new
 * app state replaces it (iOS), so it never falls back to "Erase everything?" after a wipe.
 */
internal class DefaultWipeComponent(
    componentContext: ComponentContext,
    private val service: WipeService,
    private val onOutput: (WipeComponent.Output) -> Unit,
) : WipeComponent, ComponentContext by componentContext {

    private val mutableModel = MutableValue(WipeComponent.Model(state(service.state.value), WipeService.HOLD_MILLIS))
    private var erased = false

    override val model: Value<WipeComponent.Model> = mutableModel

    init {
        coroutineScope().launch { service.state.collect(::onState) }
        // Back is Close; while erasing it is taken and ignored, so it cannot reach the screen underneath.
        backHandler.register(BackCallback(priority = BackCallback.PRIORITY_MAX) { onCloseClicked() })
        // A hold in progress ends with the screen (closed by the system back...) and when the app leaves the foreground.
        // Android keeps this component across a rotation or a theme change, so it is not destroyed then, but the
        // Activity pauses: the view that saw the press is gone and the new one would never send the release
        // (review of PR 13, finding 4).
        lifecycle.doOnPause { releaseHold() }
        lifecycle.doOnDestroy { releaseHold() }
    }

    override fun onHoldStarted() = service.holdStarted()

    override fun onHoldReleased() = service.holdReleased()

    private fun releaseHold() {
        if (service.state.value is WipeState.Holding) service.holdReleased()
    }

    override fun onCloseClicked() {
        if (mutableModel.value.state == WipeComponent.State.Erasing) return
        if (service.state.value is WipeState.Holding) service.holdReleased()
        onOutput(WipeComponent.Output.Close)
    }

    private fun onState(state: WipeState) {
        val wasErasing = mutableModel.value.state == WipeComponent.State.Erasing
        if (wasErasing && (state == WipeState.Idle || state == WipeState.Done)) {
            if (!erased) {
                erased = true
                onOutput(WipeComponent.Output.Wiped)
            }
            return
        }
        mutableModel.value = mutableModel.value.copy(state = state(state))
    }

    private fun state(state: WipeState): WipeComponent.State = when (state) {
        WipeState.Idle -> WipeComponent.State.Ready
        is WipeState.Holding -> WipeComponent.State.Holding(state.progress)
        is WipeState.Erasing, WipeState.Done -> WipeComponent.State.Erasing
        is WipeState.Failed -> WipeComponent.State.Failed
    }
}

@Inject
internal class DefaultWipeComponentFactory(private val service: WipeService) : WipeComponent.Factory {
    override fun invoke(componentContext: ComponentContext, onOutput: (WipeComponent.Output) -> Unit): WipeComponent =
        DefaultWipeComponent(componentContext, service, onOutput)
}
