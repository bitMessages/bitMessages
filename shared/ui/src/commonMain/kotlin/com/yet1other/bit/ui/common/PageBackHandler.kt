package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.backhandler.BackEvent
import com.arkivanov.essenty.backhandler.BackHandler
import kotlinx.coroutines.delay

/**
 * Stands between [target] and Decompose's back callbacks for the pages of one host.
 *
 * A finished Back closes the page in its component at once, through [onBack], whatever Decompose does with it: a press
 * is never lost, and the next one goes to whoever is next. Only the picture waits: while [isPictureHeld] the host shows
 * what it showed before ([shown]), and Decompose moves the page out of it. If Decompose drops that move, the host shows
 * the real state and the page may jump.
 *
 * A press during a push is given to Decompose as a gesture that is let go at once: it takes a gesture where the push is
 * ([CupertinoTransition.backParams]), but a stack change only after the push.
 */
internal class PageBackHandler(
    private val target: BackHandler,
    private val isPushRunning: () -> Boolean,
    private val priority: Int,
    private val onBack: () -> Unit,
) : BackHandler {
    private val callbacks = mutableMapOf<BackCallback, Callback>()
    private var leaving: BackCallback? = null

    var isPictureHeld: Boolean by mutableStateOf(false)
        private set

    /** Changes with every Back, so that the time limit of [reset] starts anew. */
    var backs: Int by mutableIntStateOf(0)
        private set

    /** Off: Back goes to whoever else handles it in [target]. */
    var isOn: Boolean = true
        set(value) {
            field = value
            callbacks.values.forEach(Callback::update)
        }

    override fun isRegistered(callback: BackCallback): Boolean = callback in callbacks

    override fun register(callback: BackCallback) {
        val own = Callback(callback)
        callbacks[callback] = own
        target.register(own)
    }

    override fun unregister(callback: BackCallback) {
        callbacks.remove(callback)?.let(target::unregister)
        if (leaving === callback) onPageLeft()
    }

    /** Decompose has moved the page out, or will not any more. */
    fun onPageLeft() {
        leaving = null
        isPictureHeld = false
    }

    /** The way out of every state: some time after the last Back nothing is held and every page takes Back again. */
    fun reset() {
        onPageLeft()
        callbacks.values.forEach {
            it.isDone = false
            it.update()
        }
    }

    private inner class Callback(private val page: BackCallback) : BackCallback(isEnabled = isOn, priority = page.priority + priority) {
        private var moved = false

        /** Its page is closed already, the callback is not gone yet. */
        var isDone = false

        fun update() {
            isEnabled = isOn && !isDone
        }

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
            if (!moved && isPushRunning()) {
                val still = BackEvent(progress = 0f)
                page.onBackStarted(still)
                page.onBackProgressed(still)
            }
            moved = false
            isDone = true
            update()
            leaving = page
            isPictureHeld = true
            // Without a gesture this ends in onPageLeft before it returns.
            page.onBack()
            backs++
            this@PageBackHandler.onBack()
        }
    }
}

/** [onBack] closes the page in its component. [priority]: of the page in [target], more than the default when it must come before others. */
@Composable
internal fun rememberPageBackHandler(
    target: BackHandler,
    transition: CupertinoTransition,
    isOn: Boolean = true,
    priority: Int = BackCallback.PRIORITY_DEFAULT,
    onBack: () -> Unit,
): PageBackHandler {
    val currentOnBack by rememberUpdatedState(onBack)
    val handler = remember(target, transition, priority) { PageBackHandler(target, transition::isPushRunning, priority) { currentOnBack() } }
    SideEffect { handler.isOn = isOn }
    if (handler.backs > 0) {
        LaunchedEffect(handler, handler.backs) {
            delay(HOLD_LIMIT_MILLIS)
            handler.reset()
        }
    }
    return handler
}

/** [state], or the one before the last Back while its page still moves out. */
@Composable
internal fun <T> PageBackHandler.shown(state: T): T {
    val last = remember(this) { Last(state) }
    if (!isPictureHeld) last.state = state
    return last.state
}

private class Last<T>(var state: T)

/** Longer than any move of a page (500 ms). */
private const val HOLD_LIMIT_MILLIS = 700L
