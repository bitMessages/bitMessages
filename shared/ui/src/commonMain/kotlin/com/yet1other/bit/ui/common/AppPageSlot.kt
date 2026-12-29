package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.extensions.compose.experimental.stack.ChildStack as AnimatedChildStack
import com.arkivanov.decompose.extensions.compose.experimental.stack.animation.stackAnimation
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.backhandler.BackHandler

/** True where [AppChildPanels] shows two panes: pages change at once there. */
internal val LocalTwoPanes = compositionLocalOf { false }

/**
 * A full page that a component keeps in a `ChildSlot`, over that component's own [content]. It comes and goes with the
 * app's page transition ([CupertinoTransition]), driven by the back gesture or not; on two panes it changes at once,
 * inside its pane. The slot is shown as a stack: [content], then the page if there is one.
 *
 * [backHandler] is the one of the component that owns [slot]. The page's callback comes after the slot's own, so it
 * takes the back event; [onBack] must close the page. [backPriority] is the one of the slot's callback.
 */
@Composable
internal fun <T : Any> AppPageSlot(
    slot: Value<ChildSlot<*, T>>,
    backHandler: BackHandler,
    onBack: (T) -> Unit,
    page: @Composable (T) -> Unit,
    modifier: Modifier = Modifier,
    backPriority: Int = BackCallback.PRIORITY_DEFAULT,
    content: @Composable () -> Unit,
) {
    val open = slot.subscribeAsState().value.child
    val transition = rememberCupertinoTransition()
    val slides = !LocalTwoPanes.current
    val pageBack = rememberPageBackHandler(backHandler, transition, isOn = slides, priority = backPriority) {
        slot.value.child?.instance?.let(onBack)
    }
    val picture = pageBack.shown(open)
    val stack: ChildStack<Any, Entry<T>> = remember(picture) {
        if (picture == null) {
            ChildStack(Under)
        } else {
            ChildStack(active = Child.Created(picture.configuration, Entry(picture.instance), picture.key), backStack = listOf(Under))
        }
    }

    AnimatedChildStack(
        stack = stack,
        modifier = modifier.clipToBounds(),
        animation = stackAnimation(
            // Decompose asks once for as long as the page is open, so the window's mode goes through [pageBack].
            predictiveBackParams = { shown ->
                shown.active.instance.page?.let { transition.backParams(pageBack) }
            },
            selector = { _, _, _, _ -> transition.animator.takeIf { slides } },
        ),
    ) { child ->
        val shown = child.instance.page
        if (shown == null) {
            content()
        } else {
            LeavingPage(closed = open?.instance !== shown) { page(shown) }
        }
    }
}

/** [page] null: the content under the page. */
private class Entry<out T : Any>(val page: T?)

private val Under: Child.Created<Any, Entry<Nothing>> =
    Child.Created(configuration = "under", instance = Entry(null), key = "under-the-page")
