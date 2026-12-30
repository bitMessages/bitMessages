package com.yet1other.bit.feature.root.launch

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.lifecycle.doOnStart
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent.Model
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent.Why
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** [tryAgain] ends this component when it opens the app. */
internal class DefaultDatabaseClosedComponent(
    componentContext: ComponentContext,
    why: Why,
    private val tryAgain: suspend () -> Unit,
    private val onErase: () -> Unit,
) : DatabaseClosedComponent, ComponentContext by componentContext {

    private val scope = coroutineScope()
    private var running: Job? = null
    private val mutableModel = MutableValue(Model(why))
    override val model: Value<Model> = mutableModel

    init {
        if (why.passes) lifecycle.doOnStart { ask() }
    }

    override fun onTryAgainClicked() {
        mutableModel.value = mutableModel.value.copy(trying = true)
        ask()
    }

    override fun onEraseClicked() {
        if (mutableModel.value.eraseEnabled) onErase()
    }

    /**
     * C11 is open, from here or by the app shortcut. The check of a damaged database ends as with a hold, so that
     * nothing opens or restarts the app under somebody who is about to erase it. The short tries go on: they leave C11
     * in front.
     */
    fun eraseOpened() {
        if (mutableModel.value.why != Why.Damaged) return
        running?.cancel()
        mutableModel.value = mutableModel.value.copy(trying = false)
    }

    private fun ask() {
        if (running?.isActive == true) return
        // Not at once: the first start comes while the stack that shows this component is still being made.
        running =
            scope.launch(Dispatchers.Main) {
                tryAgain()
                // Still here, so it did not help. An answer after a few milliseconds would look like a button that does
                // nothing.
                if (mutableModel.value.trying) delay(SHOWN_MILLIS)
                mutableModel.value = mutableModel.value.copy(trying = false)
            }
    }

    internal companion object {
        const val SHOWN_MILLIS = 600L
    }
}
