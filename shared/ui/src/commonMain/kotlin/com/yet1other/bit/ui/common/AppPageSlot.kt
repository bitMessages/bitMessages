package com.yet1other.bit.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.extensions.compose.experimental.stack.animation.stackAnimation
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.backhandler.BackHandler
import com.arkivanov.decompose.extensions.compose.experimental.stack.ChildStack as AnimatedChildStack

/** True where [AppChildPanels] shows two panes: pages change at once there. */
internal val LocalTwoPanes = compositionLocalOf { false }

/**
 * A full page that a component keeps in a `ChildSlot`, over that component's own [content]. It comes and goes with the
 * app's page transition ([CupertinoTransition]), driven by the back gesture or not; on two panes it changes at once,
 * inside its pane. The slot is shown as a stack: [content], then the page if there is one.
 *
 * [backHandler] is the one of the component that owns [slot]. The page's callback comes after the slot's own, so it
 * takes the back event; [onBack] must close the page.
 */
@Composable
internal fun <T : Any> AppPageSlot(
    slot: Value<ChildSlot<*, T>>,
    backHandler: BackHandler,
    onBack: (T) -> Unit,
    page: @Composable (T) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val open = slot.subscribeAsState().value.child
    val transition = rememberCupertinoTransition()
    val slides = !LocalTwoPanes.current
    val gestures = remember(backHandler) { SwitchedBackHandler(backHandler) }
    SideEffect { gestures.isOn = slides }
    val stack: ChildStack<Any, Entry<T>> = remember(open) {
        if (open == null) {
            ChildStack(Under)
        } else {
            ChildStack(active = Child.Created(open.configuration, Entry(open.instance), open.key), backStack = listOf(Under))
        }
    }

    AnimatedChildStack(
        stack = stack,
        modifier = modifier.clipToBounds(),
        animation = stackAnimation(
            // Decompose asks once for as long as the page is open, so the window's mode goes through [gestures].
            predictiveBackParams = { shown ->
                shown.active.instance.page?.let { transition.backParams(gestures, onBack = { onBack(it) }) }
            },
            selector = { _, _, _, _ -> transition.animator.takeIf { slides } },
        ),
    ) { child ->
        val shown = child.instance.page
        if (shown == null) {
            content()
        } else {
            // A closed page is only a picture on its way out: its component is destroyed. The transition blocks touch,
            // this blocks the actions of a screen reader.
            val closed = open?.instance !== shown
            Box(Modifier.fillMaxSize().then(if (closed) Modifier.clearAndSetSemantics { } else Modifier)) { page(shown) }
        }
    }
}

/** Passes callbacks on to [target], enabled only while [isOn]; otherwise Back goes to whoever else handles it there. */
private class SwitchedBackHandler(private val target: BackHandler) : BackHandler {
    private val callbacks = mutableSetOf<BackCallback>()

    var isOn: Boolean = false
        set(value) {
            field = value
            callbacks.forEach { it.isEnabled = value }
        }

    override fun isRegistered(callback: BackCallback): Boolean = callback in callbacks

    override fun register(callback: BackCallback) {
        callback.isEnabled = isOn
        callbacks += callback
        target.register(callback)
    }

    override fun unregister(callback: BackCallback) {
        callbacks -= callback
        target.unregister(callback)
    }
}

/** [page] null: the content under the page. */
private class Entry<out T : Any>(val page: T?)

private val Under: Child.Created<Any, Entry<Nothing>> =
    Child.Created(configuration = "under", instance = Entry(null), key = "under-the-page")
