package com.yet1other.bit.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.extensions.compose.experimental.panels.ChildPanels as DecomposeChildPanels
import com.arkivanov.decompose.extensions.compose.experimental.panels.ChildPanelsAnimators
import com.arkivanov.decompose.extensions.compose.experimental.panels.HorizontalChildPanelsLayout
import com.arkivanov.decompose.extensions.compose.experimental.stack.animation.StackAnimationScope
import com.arkivanov.decompose.extensions.compose.stack.animation.Direction
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandler

/**
 * The panels of a tab: a list, the page opened from it and a page opened from that one. On one pane each page covers
 * the one before and comes and goes with the app's page transition ([CupertinoTransition]), driven by the back gesture
 * or not. On two panes the list (40) and the newest page (60) stay side by side and pages change at once, and each
 * keeps clear only of the window's edge it touches ([Pane]).
 */
@Composable
internal fun <MC : Any, MT : Any, DC : Any, DT : Any, EC : Any, ET : Any> AppChildPanels(
    panels: Value<ChildPanels<MC, MT, DC, DT, EC, ET>>,
    backHandler: BackHandler,
    onBack: () -> Unit,
    mainChild: @Composable StackAnimationScope.(Child.Created<MC, MT>) -> Unit,
    detailsChild: @Composable StackAnimationScope.(Child.Created<DC, DT>) -> Unit,
    modifier: Modifier = Modifier,
    extraChild: @Composable StackAnimationScope.(Child.Created<EC, ET>) -> Unit = {},
    secondPanelPlaceholder: @Composable StackAnimationScope.() -> Unit = {},
) {
    val transition = rememberCupertinoTransition()
    val pageBack = rememberPageBackHandler(backHandler, transition, onBack = onBack)
    val open = panels.subscribeAsState().value
    val duringBack = rememberOpenedDuringBack(open, transition, pageBack)
    val state = key(duringBack) { pageBack.shown(open).oneByOne(isHeld = pageBack.isPictureHeld) }
    val twoPanes = state.mode != ChildPanelsMode.SINGLE
    val replacements = rememberReplacements(state, transition)
    val listKey = "${state.main.key}#${replacements.all}"
    val shownPanels =
        remember(state, listKey) {
            state.copy(main = Child.Created(state.main.configuration, state.main.instance, listKey))
        }
    // The list's saved state is kept here, out of reach of its changing key: rememberSaveable finds a value by its
    // place
    // in the composition, and movable content is its own root there.
    val listState = rememberSaveableStateHolder()
    val currentMainChild by rememberUpdatedState(mainChild)
    val list =
        remember(listState) {
            movableContentOf<StackAnimationScope, Child.Created<MC, MT>> { scope, child ->
                listState.SaveableStateProvider("list") { scope.currentMainChild(child) }
            }
        }

    CompositionLocalProvider(LocalTwoPanes provides twoPanes) {
        // A page replaced during its push: Decompose would queue the new one behind the push and lose a Back meanwhile.
        // The same for a page opened while a Back still moves the ones before it.
        key(replacements.duringPush, duringBack) {
            DecomposeChildPanels(
                panels = shownPanels,
                mainChild = { Pane(if (twoPanes) NotAtTheEnd else AtBothEdges) { list(this, it) } },
                detailsChild = { page ->
                    LeavingPage(closed = open.details?.instance !== page.instance) {
                        Pane(if (twoPanes) NotAtTheStart else AtBothEdges) { detailsChild(page) }
                    }
                },
                extraChild = { page ->
                    LeavingPage(closed = open.extra?.instance !== page.instance) {
                        Pane(if (twoPanes) NotAtTheStart else AtBothEdges) { extraChild(page) }
                    }
                },
                // A page on its way must not show over the navigation rail beside the panels.
                modifier = modifier.clipToBounds(),
                secondPanelPlaceholder = { Pane(NotAtTheStart) { secondPanelPlaceholder() } },
                layout = remember { HorizontalChildPanelsLayout(dualWeights = 0.4f to 0.6f) },
                // Without animators Decompose shows and removes a page at once.
                animators =
                    remember(transition) {
                        val single = { _: Any, mode: ChildPanelsMode, _: Direction, _: Boolean ->
                            transition.animator.takeIf { mode == ChildPanelsMode.SINGLE }
                        }
                        ChildPanelsAnimators(main = single, details = single, extra = single)
                    },
                // Decompose follows the gesture on one pane only.
                predictiveBackParams = { shown ->
                    if (shown.details != null || shown.extra != null) transition.backParams(pageBack) else null
                },
            )
        }
    }
}

/**
 * One of the panels. Its screen pads itself by the insets of the whole window, so what the pane does not touch is taken
 * away here: the open iPhone Duo has a system column at the window's end, and the list left as much empty at its own.
 */
@Composable
private fun Pane(consumed: PaddingValues, content: @Composable () -> Unit) {
    Box(Modifier.consumeWindowInsets(consumed), propagateMinConstraints = true) { content() }
}

/** More than any inset: the whole side. */
private val WholeSide = 10_000.dp
private val NotAtTheEnd = PaddingValues(end = WholeSide)
private val NotAtTheStart = PaddingValues(start = WholeSide)
private val AtBothEdges = PaddingValues()

/**
 * Two quick Backs from two levels deep: the first page still moves out in the held picture ([PageBackHandler]) while
 * both are closed in the component already. When the picture is let go, the page between must be shown once more, or
 * Decompose never learns that it was on screen: it would vanish, and the list would slide in beside nothing.
 */
@Composable
private fun <MC : Any, MT : Any, DC : Any, DT : Any, EC : Any, ET : Any> ChildPanels<MC, MT, DC, DT, EC, ET>.oneByOne(
    isHeld: Boolean,
): ChildPanels<MC, MT, DC, DT, EC, ET> {
    val last = remember { LastPanels(this, isHeld) }
    var steps by remember { mutableIntStateOf(0) }
    val before = last.panels
    val skipsPage =
        last.isHeld &&
            !isHeld &&
            before.extra != null &&
            details == null &&
            mode == ChildPanelsMode.SINGLE &&
            before.mode == ChildPanelsMode.SINGLE
    val shown = if (skipsPage) before.copy(extra = null) else this
    last.panels = shown
    last.isHeld = isHeld
    // The next frame goes on to the real state, and the page between leaves as after any Back.
    if (skipsPage) SideEffect { steps++ }
    // Read here, so that the step composes this again.
    steps
    return shown
}

private class LastPanels<MC : Any, MT : Any, DC : Any, DT : Any, EC : Any, ET : Any>(
    var panels: ChildPanels<MC, MT, DC, DT, EC, ET>,
    var isHeld: Boolean,
)

/**
 * Counts the pages that open on one pane while a Back still moves others, as a notification does: touch is blocked
 * then. The host starts anew for such a page, which is in place at once, as one that replaces another during a push.
 *
 * Decompose has a stack for each panel, and they end a move at different times. The list's stack is ready for the next
 * move at once, the page's stack only when the old page is out. So the list left for the new page while that one still
 * waited, and beside the list was nothing; or the list stayed composed under the new page, readable for a screen
 * reader.
 */
@Composable
private fun rememberOpenedDuringBack(
    open: ChildPanels<*, *, *, *, *, *>,
    transition: CupertinoTransition,
    pageBack: PageBackHandler,
): Int {
    // Saved for the same reason as [Replacements.duringPush].
    val last = rememberSaveable(saver = OpenPages.Saver) { OpenPages() }
    // Not the keys: the same chat opened again has the key of the page that leaves.
    val pages = listOfNotNull(open.details?.instance, open.extra?.instance)
    val isOpened = pages.any { page -> last.pages.none { it === page } }
    if (isOpened && open.mode == ChildPanelsMode.SINGLE && (transition.isPopRunning() || pageBack.isPictureHeld)) {
        pageBack.onPageLeft()
        last.duringBack++
    }
    last.pages = pages
    return last.duringBack
}

private class OpenPages(var pages: List<Any> = emptyList(), var duringBack: Int = 0) {
    companion object {
        val Saver = Saver<OpenPages, Int>(save = { it.duringBack }, restore = { OpenPages(duringBack = it) })
    }
}

/**
 * Counts the pages that took the place of another on one pane.
 *
 * [Replacements.all] makes the list's key for Decompose a new one each time. Decompose closes a page when the list's
 * stack and the page's stack have both answered Back, through a handler it makes anew for every state of the panels.
 * Each stack takes the new handler only when its own keys change. After a replacement that is the page's stack alone:
 * Back was answered by one of two, and a gesture ended on a blank screen. The list is covered then, so its key can
 * change unseen; it stays the same when a page opens or closes.
 *
 * [Replacements.duringPush] makes the host start anew: the new page is in place at once, without a push of its own.
 * Decompose would let the first push end before it even shows the new page, and a Back until then left a blank screen.
 * Touch is blocked during a push, so only the app itself can replace a page there.
 */
@Composable
private fun rememberReplacements(panels: ChildPanels<*, *, *, *, *, *>, transition: CupertinoTransition): Replacements {
    // Saved: [Replacements.duringPush] is part of the place where a page finds its own saved state.
    val last = rememberSaveable(saver = Replacements.Saver) { Replacements() }
    val details = panels.details?.key
    val replaced = last.details != null && details != null && details != last.details
    if (replaced && panels.mode == ChildPanelsMode.SINGLE) {
        last.all++
        if (transition.isPushRunning()) last.duringPush++
    }
    last.details = details
    return last
}

private class Replacements(var details: Any? = null, var all: Int = 0, var duringPush: Int = 0) {
    companion object {
        val Saver = Saver<Replacements, Int>(save = { it.duringPush }, restore = { Replacements(duringPush = it) })
    }
}
