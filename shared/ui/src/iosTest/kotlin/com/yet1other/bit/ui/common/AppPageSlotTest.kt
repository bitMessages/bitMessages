package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.decompose.router.slot.dismiss
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackEvent
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.doOnDestroy
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.resources.AppTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A page in a real Decompose slot that also handles Back itself: a red page over white content. */
@OptIn(ExperimentalTestApi::class)
class AppPageSlotTest {

    private var outerBacks = 0
    private val back = BackDispatcher().apply { register(BackCallback { outerBacks++ }) }
    private val places = PagePlaces()
    private var twoPanes by mutableStateOf(false)
    private val owner = Owner(DefaultComponentContext(LifecycleRegistry().apply { resume() }, backHandler = back))

    @Test
    fun aClosedPageIsDrawnUntilItHasLeftButNotOfferedToScreenReaders() = runSlot {
        owner.navigation.activate("page")
        frames(3)
        val opening = x("page")
        assertTrue(opening > 0f && opening < width(), "opening at $opening")
        assertTrue(x("content") < 0f)
        frames(60)
        assertEquals(0f, x("page"))
        assertEquals(0, count("content"))

        owner.navigation.dismiss()
        frames(2)
        assertEquals(1, owner.destroyed)
        assertEquals(Color.Red, pixel(width() - 5), "the page is not drawn on its way out")
        assertTrue(x("content") < 0f)
        assertEquals(0, count("page"), "a screen reader can still act on a destroyed page")
        frames(60)
        assertEquals(Color.White, pixel(width() - 5))
        assertEquals(0f, x("content"))
    }

    @Test
    fun theGestureWinsOverTheSlotsOwnBackAndClosesOnce() = runSlot {
        owner.navigation.activate("page")
        frames(60)

        gesture(0.4f)
        assertEquals(0.4f * width(), x("page"), absoluteTolerance = 1f)
        assertEquals(-0.6f * 0.25f * width(), x("content"), absoluteTolerance = 1f)
        back.cancelPredictiveBack()
        frames(60)
        assertEquals(0f, x("page"))
        assertEquals(0, count("content"))
        assertEquals(0, owner.closed)

        gesture(0.5f)
        back.back()
        assertEquals(1, owner.closed, "the component must not wait for the picture")
        frames(2)
        assertTrue(places.isShown("page") && places.x("page") >= 0.5f * width(), "the page is gone at once")
        frames(60)
        assertEquals(1, owner.closed)
        assertEquals(1, owner.destroyed)
        assertEquals(0, count("page"))
        assertEquals(0f, x("content"))
    }

    @Test
    fun aBackPressSlidesThePageOut() = runSlot {
        owner.navigation.activate("page")
        frames(60)
        back.back()
        frames(3)
        assertEquals(1, owner.closed)
        assertTrue(x("content") < 0f)
    }

    @Test
    fun onTwoPanesThePageChangesAtOnceAndBackClosesIt() =
        runSlot(twoPanes = true) {
            owner.navigation.activate("page")
            frames(3)
            assertEquals(0f, x("page"))
            assertEquals(0, count("content"))

            gesture(0.5f)
            assertEquals(0f, x("page"))
            back.back()
            frames(3)
            assertEquals(1, owner.destroyed)
            assertEquals(0f, x("content"))
            assertEquals(0, count("page"))
        }

    /** An iPhone rotated while the page is open: two panes to one, and back. */
    @Test
    fun theGestureFollowsTheWindowThePageIsInNow() =
        runSlot(twoPanes = true) {
            owner.navigation.activate("page")
            frames(3)

            twoPanes = false
            frames(3)
            gesture(0.5f)
            assertEquals(0.5f * width(), x("page"), absoluteTolerance = 1f)
            back.cancelPredictiveBack()
            frames(60)

            twoPanes = true
            frames(3)
            gesture(0.5f)
            assertEquals(0f, x("page"))
            back.back()
            frames(3)
            assertEquals(1, owner.destroyed)
            assertEquals(0, count("page"))
        }

    @Test
    fun aHandlerInsideThePageGetsBackBeforeThePage() = runSlot {
        owner.navigation.activate("page")
        frames(60)

        owner.nested.isEnabled = true
        gesture(0.5f)
        assertEquals(0f, x("page"), "the page follows a gesture that is not its own")
        back.back()
        frames(60)
        assertEquals(1, owner.nestedCalls)
        assertEquals(0, owner.closed)

        owner.nested.isEnabled = false
        back.back()
        frames(60)
        assertEquals(1, owner.nestedCalls)
        assertEquals(1, owner.closed)
        assertEquals(0, count("page"))
    }

    @Test
    fun backDuringThePushClosesThePage() = runSlot {
        owner.navigation.activate("page")
        frames(3)
        back.back()
        frames(120)
        assertEquals(1, owner.closed)
        assertEquals(0, count("page"))
        assertEquals(0f, x("content"))
    }

    @Test
    fun backInTheFirstFramesOfAPageClosesIt() = runSlot {
        for (count in 1..5) {
            owner.destroyed = 0
            owner.navigation.activate("page")
            frames(count)
            back.back()
            frames(120)
            assertEquals(1, owner.destroyed, "after $count frames")
            assertEquals(0f, x("content"), "after $count frames")
            assertEquals(0, outerBacks)
        }
    }

    @Test
    fun theSecondQuickBackGoesToWhatIsUnderThePage() = runSlot {
        owner.navigation.activate("page")
        frames(4)
        back.back()
        frames(2)
        back.back()
        frames(120)
        assertEquals(1, owner.destroyed)
        assertEquals(1, outerBacks)
        assertEquals(0f, x("content"))
    }

    /** Back in the middle of a push: both pages turn around where they are, frame by frame. */
    @Test
    fun backDuringThePushTurnsItAround() = runSlot {
        owner.navigation.activate("page")
        frames(4)
        assertTurnsAround { back.back() }
    }

    /** Android may announce a press as a gesture that never moves. */
    @Test
    fun backAnnouncedAsAGestureTurnsThePushAround() = runSlot {
        owner.navigation.activate("page")
        frames(4)
        assertTurnsAround {
            back.startPredictiveBack(BackEvent(progress = 0f))
            back.back()
        }
    }

    @Test
    fun aGestureDuringThePushTakesThePageWhereItIs() = runSlot {
        owner.navigation.activate("page")
        frames(4)
        val from = x("page")
        back.startPredictiveBack(BackEvent(progress = 0f))
        back.progressPredictiveBack(BackEvent(progress = 0f))
        frames(2)
        assertEquals(from, x("page"), absoluteTolerance = 1f)
        back.progressPredictiveBack(BackEvent(progress = 0.5f))
        frames(2)
        assertEquals((from + onRoot().fetchSemanticsNode().size.width) / 2, x("page"), absoluteTolerance = 1f)
        back.cancelPredictiveBack()
        frames(60)
        assertEquals(0f, x("page"))
        assertEquals(0, count("content"))
        assertEquals(0, owner.closed)
    }

    private fun ComposeUiTest.assertTurnsAround(press: () -> Unit) {
        val width = onRoot().fetchSemanticsNode().size.width
        var last = places.x("page")
        assertTrue(last > 0.02f * width && last < 0.9f * width, "not part way: $last")
        press()
        var frames = 0
        while (places.isShown("page")) {
            frames(1)
            frames++
            assertTrue(places.isShown("content"), "frame $frames: nothing under the page")
            val page = if (places.isShown("page")) places.x("page") else width.toFloat()
            assertTrue(page >= last - 1f && page - last < 0.25f * width, "frame $frames: from $last to $page")
            assertEquals(
                -0.25f * (width - page),
                places.x("content"),
                absoluteTolerance = 2f,
                message = "frame $frames: apart",
            )
            last = page
        }
        assertTrue(frames <= 31, "longer than a pop: $frames frames")
        frames(60)
        assertEquals(1, owner.closed)
        assertEquals(0f, x("content"))
    }

    private class Owner(context: ComponentContext) : ComponentContext by context {
        val navigation = SlotNavigation<String>()
        var closed = 0
        var destroyed = 0
        var nestedCalls = 0

        /** Something open inside the page: a dialog, a selection. */
        val nested = BackCallback(isEnabled = false) { nestedCalls++ }
        val slot =
            childSlot(source = navigation, serializer = null, handleBackButton = true) { name, child ->
                child.lifecycle.doOnDestroy { destroyed++ }
                child.backHandler.register(nested)
                name
            }

        fun close() {
            closed++
            navigation.dismiss()
        }
    }

    private fun runSlot(twoPanes: Boolean = false, test: ComposeUiTest.() -> Unit) = runComposeUiTest {
        this@AppPageSlotTest.twoPanes = twoPanes
        mainClock.autoAdvance = false
        setContent {
            AppTheme(darkTheme = false) {
                CompositionLocalProvider(LocalTwoPanes provides this@AppPageSlotTest.twoPanes) {
                    AppPageSlot(
                        slot = owner.slot,
                        backHandler = owner.backHandler,
                        onBack = { owner.close() },
                        page = { Box(Modifier.fillMaxSize().then(places.page("page")).background(Color.Red)) },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(Modifier.fillMaxSize().then(places.page("content")).background(Color.White))
                    }
                }
            }
        }
        frames(5)
        test()
    }

    private fun ComposeUiTest.gesture(progress: Float) {
        back.startPredictiveBack(BackEvent(progress = 0f))
        back.progressPredictiveBack(BackEvent(progress = progress))
        frames(2)
    }

    private fun ComposeUiTest.frames(count: Int) = repeat(count) { mainClock.advanceTimeByFrame() }

    private fun ComposeUiTest.x(tag: String): Float = onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.x

    private fun ComposeUiTest.count(tag: String): Int = onAllNodesWithTag(tag).fetchSemanticsNodes().size

    private fun ComposeUiTest.width(): Int = onRoot().fetchSemanticsNode().size.width

    private fun ComposeUiTest.pixel(x: Int): Color = onRoot().captureToImage().toPixelMap().let { it[x, it.height / 2] }
}
