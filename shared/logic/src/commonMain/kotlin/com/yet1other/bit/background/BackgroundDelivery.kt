package com.yet1other.bit.background

import com.arkivanov.essenty.lifecycle.Lifecycle
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.domain.wipe.WipeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Lets [this] graph finish what it was sending when the app leaves the screen (ADR-059, step 3), until an emergency
 * wipe starts. [lifecycle] is the app's: stopped means off the screen. Main thread, once per graph.
 */
fun AppGraph.deliverInBackground(lifecycle: Lifecycle, time: BackgroundTime) =
    BackgroundDelivery(lifecycle, deliveryProgress.delivering, wipeService.state, time, MainScope()).start()

/**
 * Borrows time from the system while the app is off the screen and something is being delivered. The loan ends with the
 * last ack, on the way back to the screen, when the erasing starts, or when the system wants it back; after the last
 * one nothing is borrowed until the app was on screen again.
 *
 * All calls on one thread, so a loan has one owner and ends once. Leaving the screen asks at once, without a dispatch:
 * the system may suspend the app right after it.
 */
internal class BackgroundDelivery(
    private val lifecycle: Lifecycle,
    private val delivering: StateFlow<Boolean>,
    private val wipe: StateFlow<WipeState>,
    private val time: BackgroundTime,
    private val scope: CoroutineScope,
) {
    /** The app left the screen and the system has not refused more time since. */
    private var mayBorrow = false
    private var loan: BackgroundTime.Loan? = null

    private val screen =
        object : Lifecycle.Callbacks {
            override fun onStart() {
                mayBorrow = false
                update()
            }

            override fun onStop() {
                mayBorrow = true
                update()
            }
        }

    fun start() {
        lifecycle.subscribe(screen)
        // Also what is sent just before the app leaves and reaches the delivery a moment later.
        scope.launch { delivering.collect { update() } }
        scope.launch {
            wipe.first { it is WipeState.Erasing || it is WipeState.Failed }
            lifecycle.unsubscribe(screen)
            refuse()
            scope.cancel()
        }
    }

    private fun update() {
        if (mayBorrow && delivering.value) borrow() else end()
    }

    private fun borrow() {
        if (loan != null) return
        loan = time.borrow(onExpired = ::refuse)
        // No time, or it was over before it was ours.
        if (loan == null || !mayBorrow) refuse()
    }

    private fun refuse() {
        mayBorrow = false
        end()
    }

    private fun end() {
        val ended = loan ?: return
        loan = null
        ended.end()
    }
}
