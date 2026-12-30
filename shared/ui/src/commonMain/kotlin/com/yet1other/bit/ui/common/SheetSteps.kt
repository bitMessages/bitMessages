package com.yet1other.bit.ui.common

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.arkivanov.decompose.extensions.compose.experimental.stack.ChildStack
import com.arkivanov.decompose.extensions.compose.experimental.stack.animation.StackAnimationScope
import com.arkivanov.decompose.extensions.compose.experimental.stack.animation.StackAnimator
import com.arkivanov.decompose.extensions.compose.experimental.stack.animation.stackAnimation
import com.arkivanov.decompose.extensions.compose.stack.animation.Direction
import com.arkivanov.decompose.extensions.compose.stack.animation.isFront
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.resources.LocalReduceMotion
import com.yet1other.bit.resources.ReducedMotionScheme

/**
 * The steps of a sheet: the next one comes from the end edge by 30 dp and fades in, Back is the same from the other
 * side (Handoff board). Neither takes a touch until the change is over (Decompose sees to that). Reduce motion only
 * fades. Every step must fill the sheet, so that it keeps its height.
 */
@Composable
internal fun <T : Any> SheetSteps(
    stack: Value<ChildStack<*, T>>,
    modifier: Modifier = Modifier,
    step: @Composable (T) -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val layoutDirection = LocalLayoutDirection.current
    val animator = remember(reduceMotion, layoutDirection) { StepAnimator(reduceMotion, layoutDirection) }
    ChildStack(stack, modifier, stackAnimation(animator)) { step(it.instance) }
}

private class StepAnimator(private val reduceMotion: Boolean, private val layoutDirection: LayoutDirection) :
    StackAnimator {

    @Composable
    override fun StackAnimationScope.animate(direction: Direction): Modifier {
        val shown =
            transition.animateFloat(
                transitionSpec = {
                    if (reduceMotion) tween(ReducedMotionScheme.FastFadeMillis, easing = LinearEasing)
                    else tween(STEP_MILLIS)
                },
                label = "step",
            ) {
                if (it == EnterExitState.Visible) 1f else 0f
            }
        return Modifier.graphicsLayer {
            alpha = shown.value
            if (!reduceMotion) {
                val side = (if (direction.isFront) 1 else -1) * (if (layoutDirection == LayoutDirection.Ltr) 1 else -1)
                translationX = side * (1 - shown.value) * StepShift.toPx()
            }
        }
    }
}

private const val STEP_MILLIS = 300
private val StepShift = 30.dp

/**
 * Back for a step inside an open sheet. A sheet is a window of its own, so Back never reaches Decompose while it is
 * open, and the sheet itself would close all of its steps. This one stands inside the sheet's content and is asked
 * first; [enabled] is false on the first step.
 */
@Composable
internal fun SheetStepBack(enabled: Boolean, onBack: () -> Unit) {
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = enabled,
        onBackCompleted = onBack,
    )
}
