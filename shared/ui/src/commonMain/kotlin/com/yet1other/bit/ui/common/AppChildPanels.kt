package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.extensions.compose.experimental.panels.ChildPanelsAnimators
import com.arkivanov.decompose.extensions.compose.experimental.panels.HorizontalChildPanelsLayout
import com.arkivanov.decompose.extensions.compose.experimental.stack.animation.StackAnimationScope
import com.arkivanov.decompose.extensions.compose.stack.animation.Direction
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandler
import com.arkivanov.decompose.extensions.compose.experimental.panels.ChildPanels as DecomposeChildPanels

/**
 * The panels of a tab: a list, the page opened from it and a page opened from that one. On one pane each page covers
 * the one before and comes and goes with the app's page transition ([CupertinoTransition]), driven by the back gesture
 * or not. On two panes the list (40) and the newest page (60) stay side by side and pages change at once.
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
    val state = panels.subscribeAsState().value
    val twoPanes = state.mode != ChildPanelsMode.SINGLE

    CompositionLocalProvider(LocalTwoPanes provides twoPanes) {
        DecomposeChildPanels(
            panels = state,
            mainChild = mainChild,
            detailsChild = { page ->
                LeavingPage(closed = state.details?.instance !== page.instance) { detailsChild(page) }
            },
            extraChild = { page ->
                LeavingPage(closed = state.extra?.instance !== page.instance) { extraChild(page) }
            },
            // A page on its way must not show over the navigation rail beside the panels.
            modifier = modifier.clipToBounds(),
            secondPanelPlaceholder = secondPanelPlaceholder,
            layout = remember { HorizontalChildPanelsLayout(dualWeights = 0.4f to 0.6f) },
            // Without animators Decompose shows and removes a page at once.
            animators = remember(transition) {
                val single = { _: Any, mode: ChildPanelsMode, _: Direction, _: Boolean ->
                    transition.animator.takeIf { mode == ChildPanelsMode.SINGLE }
                }
                ChildPanelsAnimators(main = single, details = single, extra = single)
            },
            // Decompose follows the gesture on one pane only.
            predictiveBackParams = { shown ->
                if (shown.details != null || shown.extra != null) transition.backParams(backHandler, onBack) else null
            },
        )
    }
}
