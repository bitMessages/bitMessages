package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.backhandler.BackEvent
import com.arkivanov.essenty.backhandler.BackHandler

/**
 * Stands between [target] and Decompose's back callbacks for the pages of one host.
 *
 * Decompose plays a stack change that comes during a push only after the push, from the end positions, and removes the
 * page under it for a frame. A gesture it takes at once, with both pages kept. So a Back press during a push is given
 * to it as a gesture that is let go at once, and [CupertinoTransition.backParams] starts it where the push is. The page
 * then closes when it has left; a press in that time is kept for the page after it.
 */
internal class PageBackHandler(
    private val target: BackHandler,
    private val isPushRunning: () -> Boolean,
) : BackHandler {
    private val callbacks = mutableMapOf<BackCallback, BackCallback>()

    /** The callback whose page is closing. */
    private var closing: BackCallback? = null
    private var pressesWhileClosing = 0

    /** Off: Back goes to whoever else handles it in [target]. */
    var isOn: Boolean = true
        set(value) {
            field = value
            callbacks.values.forEach { it.isEnabled = value }
        }

    override fun isRegistered(callback: BackCallback): Boolean = callback in callbacks

    override fun register(callback: BackCallback) {
        val own = Callback(callback)
        callbacks[callback] = own
        target.register(own)
    }

    override fun unregister(callback: BackCallback) {
        callbacks.remove(callback)?.let(target::unregister)
        if (closing === callback) finishClosing()
    }

    /** Decompose is done with the page: runs [onBack] for it, and again for every press it has not seen. */
    fun close(onBack: () -> Unit) {
        val times = 1 + finishClosing()
        repeat(times) { onBack() }
    }

    private fun finishClosing(): Int {
        closing = null
        return pressesWhileClosing.also { pressesWhileClosing = 0 }
    }

    private inner class Callback(private val page: BackCallback) : BackCallback(isEnabled = isOn, priority = page.priority) {
        private var moved = false

        override fun onBackStarted(backEvent: BackEvent) {
            moved = false
            page.onBackStarted(backEvent)
        }

        override fun onBackProgressed(backEvent: BackEvent) {
            moved = true
            page.onBackProgressed(backEvent)
        }

        override fun onBackCancelled() = page.onBackCancelled()

        override fun onBack() {
            if (closing != null) {
                pressesWhileClosing++
                return
            }
            if (!moved && isPushRunning()) {
                val still = BackEvent(progress = 0f)
                page.onBackStarted(still)
                page.onBackProgressed(still)
            }
            moved = false
            closing = page
            page.onBack()
        }
    }
}

@Composable
internal fun rememberPageBackHandler(
    target: BackHandler,
    transition: CupertinoTransition,
    isOn: Boolean = true,
): PageBackHandler {
    val handler = remember(target, transition) { PageBackHandler(target, transition::isPushRunning) }
    SideEffect { handler.isOn = isOn }
    return handler
}
