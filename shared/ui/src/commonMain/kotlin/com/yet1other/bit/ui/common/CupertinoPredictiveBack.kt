package com.yet1other.bit.ui.common

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import com.arkivanov.decompose.extensions.compose.experimental.stack.animation.PredictiveBackParams
import com.arkivanov.decompose.extensions.compose.experimental.stack.animation.StackAnimationScope
import com.arkivanov.decompose.extensions.compose.experimental.stack.animation.StackAnimator
import com.arkivanov.decompose.extensions.compose.stack.animation.Direction
import com.arkivanov.decompose.extensions.compose.stack.animation.isFront
import com.arkivanov.decompose.extensions.compose.stack.animation.predictiveback.PredictiveBackAnimatable
import com.arkivanov.essenty.backhandler.BackEvent
import com.yet1other.bit.resources.LocalReduceMotion
import com.yet1other.bit.resources.ReducedMotionScheme

/**
 * The app's one page transition, in the iOS style: the top page slides in from the end edge and out to it, the page
 * under it moves by a quarter of the width and dims. [animator] runs a plain push and pop, [backParams] the same look
 * driven by the back gesture. Right-to-left mirrors both.
 *
 * Reduce motion: nothing moves. The top page fades in and out over the page under it; a back gesture leaves the page
 * where it is and fades it out when the finger lifts.
 *
 * Only translation, alpha and a dim are animated, never a shape: Decompose's own animatables animate a corner radius
 * whose spring could go below zero on a cancelled gesture and crash ("Corner size in Px can't be negative", 3.5.0).
 */
@Stable
internal class CupertinoTransition(private val isMotionReduced: () -> Boolean) {

    /** The progress of the page that is coming in, while it does. */
    private var push: State<Float>? = null

    /** The pages that a Back moves without the finger: the one that leaves and the one it uncovers. */
    private var popped = 0

    val animator: StackAnimator =
        CupertinoStackAnimator(
            isMotionReduced = isMotionReduced,
            onPushStarted = { push = it },
            onPushEnded = { if (push === it) push = null },
            onPopStarted = { popped++ },
            onPopEnded = { popped-- },
        )

    fun isPushRunning(): Boolean = push != null

    fun isPopRunning(): Boolean = popped > 0

    fun backParams(backHandler: PageBackHandler): PredictiveBackParams =
        PredictiveBackParams(
            backHandler = backHandler,
            onBack = backHandler::onPageLeft,
            animatable = { event ->
                CupertinoPredictiveBackAnimatable(event, start = push?.value ?: 0f, reduceMotion = isMotionReduced())
            },
        )
}

@Composable
internal fun rememberCupertinoTransition(): CupertinoTransition {
    // Read when a transition starts: Decompose keeps the back params for as long as a page is open.
    val reduceMotion by rememberUpdatedState(LocalReduceMotion.current)
    return remember { CupertinoTransition { reduceMotion } }
}

/**
 * A page of the transition. Once [closed] it is only a picture on its way out: its component is destroyed. The
 * transition blocks touch, this blocks the actions of a screen reader.
 */
@Composable
internal fun LeavingPage(closed: Boolean, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().then(if (closed) Modifier.clearAndSetSemantics {} else Modifier)) { content() }
}

/** Can't be anonymous: https://github.com/JetBrains/compose-jb/issues/2688 */
private class CupertinoStackAnimator(
    private val isMotionReduced: () -> Boolean,
    private val onPushStarted: (State<Float>) -> Unit,
    private val onPushEnded: (State<Float>) -> Unit,
    private val onPopStarted: () -> Unit,
    private val onPopEnded: () -> Unit,
) : StackAnimator {

    @Composable
    override fun StackAnimationScope.animate(direction: Direction): Modifier {
        val reduceMotion = isMotionReduced()
        // The same scale as the gesture's: 0 = the top page is in place, 1 = it is gone. Both pages must animate it,
        // moving or not: a page without a running animation leaves the composition at once.
        val progress =
            transition.animateFloat(
                transitionSpec = { if (reduceMotion) ReducedFade else PushSpec },
                label = "page",
            ) { state ->
                if ((state == EnterExitState.Visible) == direction.isFront) 0f else 1f
            }
        if (direction == Direction.ENTER_FRONT) {
            DisposableEffect(progress) {
                onPushStarted(progress)
                onDispose { onPushEnded(progress) }
            }
        }
        if (direction == Direction.EXIT_FRONT || direction == Direction.ENTER_BACK) {
            DisposableEffect(progress) {
                onPopStarted()
                onDispose { onPopEnded() }
            }
        }
        // A page that is still coming back when it has to leave goes on from its place under the other one.
        val place = remember { PagePlace() }
        val start = remember(transition) { place.under }
        return if (direction.isFront) {
            place.under = 0f
            if (start > 0f) {
                Modifier.pageUnder(reduceMotion) { 1f - start * (1f - progress.value) }
                    .topPage(reduceMotion) { progress.value }
            } else {
                Modifier.topPage(reduceMotion) { progress.value }
            }
        } else {
            Modifier.pageUnder(reduceMotion) { progress.value.also { place.under = 1f - it } }
        }
    }
}

/** [under]: how far the page is under another one, 1 = covered. Written where it is drawn. */
private class PagePlace(var under: Float = 0f)

/** [start]: where the page is when the gesture takes it, not 0 during a push. The finger moves it on from there. */
private class CupertinoPredictiveBackAnimatable(
    initialEvent: BackEvent,
    private val start: Float,
    private val reduceMotion: Boolean,
) : PredictiveBackAnimatable {

    private val progress = Animatable(if (reduceMotion) start else progressOf(initialEvent))

    override val exitModifier: Modifier = Modifier.topPage(reduceMotion) { progress.value }

    override val enterModifier: Modifier = Modifier.pageUnder(reduceMotion) { progress.value }

    override suspend fun animate(event: BackEvent) {
        if (!reduceMotion) progress.snapTo(progressOf(event))
    }

    override suspend fun cancel() {
        progress.animateTo(0f, settleSpec())
    }

    override suspend fun finish() {
        progress.animateTo(1f, settleSpec())
    }

    private fun progressOf(event: BackEvent): Float = start + (1f - start) * event.progress

    private fun settleSpec(): FiniteAnimationSpec<Float> = if (reduceMotion) ReducedFade else spring()
}

/**
 * The page that comes and goes; [progress] 0 = in place, 1 = gone. Its values may overshoot: nothing here can throw.
 */
private fun Modifier.topPage(reduceMotion: Boolean, progress: () -> Float): Modifier =
    if (reduceMotion) {
        graphicsLayer { alpha = (1f - progress()).coerceIn(0f, 1f) }
    } else {
        slide(progress)
    }

/** The page the top one covers; [progress] 0 = covered, 1 = in place. */
private fun Modifier.pageUnder(reduceMotion: Boolean, progress: () -> Float): Modifier =
    if (reduceMotion) {
        this
    } else {
        slide { (progress() - 1f) * PARALLAX }
            .drawWithContent {
                drawContent()
                drawRect(Color.Black, alpha = ((1f - progress()) * MAX_DIM).coerceIn(0f, 1f))
            }
    }

/** Moves the page by [fraction] of its width towards the end edge (right, or left in a right-to-left layout). */
private fun Modifier.slide(fraction: () -> Float): Modifier = layout { measurable, constraints ->
    val page = measurable.measure(constraints)
    val toEnd = if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
    layout(page.width, page.height) {
        // Read in the layer block, so a frame moves the layer and measures nothing.
        page.placeWithLayer(0, 0) { translationX = fraction() * toEnd * page.width }
    }
}

private const val PARALLAX = 0.25f
private const val MAX_DIM = 0.25f

private val PushSpec: FiniteAnimationSpec<Float> =
    tween(durationMillis = 500, easing = CubicBezierEasing(0.2833f, 0.99f, 0.31833f, 0.99f))

private val ReducedFade: FiniteAnimationSpec<Float> = tween(ReducedMotionScheme.FadeMillis, easing = LinearEasing)
