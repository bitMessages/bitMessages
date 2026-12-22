package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackEvent
import com.yet1other.bit.resources.AppTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the page transition draws and blocks, on plain coloured pages: a white list under a red page. */
@OptIn(ExperimentalTestApi::class)
class AppChildPanelsTest {

    private val panels = MutableValue(
        ChildPanels<String, String, String, String, String, String>(main = Child.Created("list", "list")),
    )
    private val back = BackDispatcher()
    private var listClicks = 0
    private var closes = 0
    private var hostShown by mutableStateOf(true)

    /** Counts the lists that started without a saved state. */
    private var listsMade = 0

    @Test
    fun thePageUnderDimsInAPushAndInAGesture() = runPanels {
        open()
        frames(3)
        assertDimmed(pixel(10))
        frames(60)

        back.startPredictiveBack(BackEvent(progress = 0f))
        back.progressPredictiveBack(BackEvent(progress = 0.5f))
        frames(2)
        // Half way the list has half of its 25 % dim.
        assertEquals(1f - 0.125f, pixel(10).red, absoluteTolerance = 0.02f)
        assertDimmed(pixel(10))
        back.cancelPredictiveBack()
        frames(60)
        assertEquals(Color.Red, pixel(10))
    }

    @Test
    fun rightToLeftMirrorsThePushAndTheGesture() = runPanels(LayoutDirection.Rtl) {
        val rest = x("list")
        open()
        frames(5)
        assertTrue(x("page") < rest, "the page must come from the left")
        assertTrue(x("list") > rest, "the list must leave to the right")
        frames(60)

        back.startPredictiveBack(BackEvent(progress = 0f, swipeEdge = BackEvent.SwipeEdge.RIGHT))
        back.progressPredictiveBack(BackEvent(progress = 0.5f, swipeEdge = BackEvent.SwipeEdge.RIGHT))
        frames(2)
        assertTrue(x("page") < rest && x("list") > rest)
    }

    @Test
    fun theListTakesNoTapsWhileThePageComesIn() = runPanels {
        open()
        frames(3)
        assertTrue(x("page") > 20f)
        onRoot().performTouchInput { click(Offset(20f, 20f)) }
        frames(60)
        assertEquals(0, listClicks)
    }

    /** The panels start [INSET] in, as beside the navigation rail: the list moves out to the left, unseen there. */
    @Test
    fun aMovingPageStaysInsideThePanels() = runPanels(inset = true) {
        open()
        frames(3)
        val edge = (INSET * density.density).toInt()
        assertTrue(x("list") < edge - 2)
        assertEquals(Color.Blue, pixel(edge - 2))
    }

    @Test
    fun reduceMotionCrossfadesOverTheListInPlace() = runPanels(reduceMotion = true) {
        open()
        frames(5)
        val mid = pixel(10)
        assertEquals(1f, mid.red, absoluteTolerance = 0.02f)
        assertTrue(mid.green > 0.1f && mid.green < 0.9f, "no fade: $mid")
        frames(60)
        assertEquals(Color.Red, pixel(10))
    }

    @Test
    fun aClosedPageIsDrawnUntilItHasLeftButNotOfferedToScreenReaders() = runPanels {
        open()
        frames(60)
        back.back()
        frames(2)
        assertEquals(Color.Red, pixel(onRoot().fetchSemanticsNode().size.width - 5))
        assertEquals(0, count("page"))
        frames(60)
        assertEquals(0f, x("list"))
    }

    /** Another chat opened over an open one: Decompose alone would leave Back split between two handlers. */
    @Test
    fun backClosesAPageThatReplacedAnother() = runPanels {
        open()
        frames(60)
        open("second")
        frames(60)
        assertEquals(0, count("page"))
        back.back()
        frames(60)
        assertEquals(1, closes)
        assertEquals(0f, x("list"))
        assertEquals(1, listsMade, "the list lost its saved state")
    }

    @Test
    fun theGestureShowsTheListUnderAPageThatReplacedAnother() = runPanels {
        open()
        frames(60)
        open("second")
        frames(60)
        back.startPredictiveBack(BackEvent(progress = 0f))
        back.progressPredictiveBack(BackEvent(progress = 0.5f))
        frames(2)
        val half = 0.5f * onRoot().fetchSemanticsNode().size.width
        assertEquals(half, x("second"), absoluteTolerance = 1f)
        assertEquals(-0.25f * half, x("list"), absoluteTolerance = 1f)
        back.back()
        frames(60)
        assertEquals(1, closes)
        assertEquals(0f, x("list"))
        assertEquals(1, listsMade, "the list lost its saved state")
    }

    /** The host leaves and comes back, as a tab does. */
    @Test
    fun theListKeepsItsSavedStateWhenTheHostComesBack() = runPanels {
        hostShown = false
        frames(3)
        assertEquals(0, count("list"))
        hostShown = true
        frames(3)
        assertEquals(1, count("list"))
        assertEquals(1, listsMade)
    }

    @Test
    fun backDuringThePushClosesThePage() = runPanels {
        open()
        frames(3)
        back.back()
        frames(120)
        assertEquals(1, closes)
        assertEquals(0, count("page"))
        assertEquals(0f, x("list"))
    }

    /** Back in the middle of a push: both pages turn around where they are, frame by frame. */
    @Test
    fun backDuringThePushTurnsItAround() = runPanels {
        open()
        frames(4)
        assertTurnsAround { back.back() }
    }

    /** Android may announce a press as a gesture that never moves. */
    @Test
    fun backAnnouncedAsAGestureTurnsThePushAround() = runPanels {
        open()
        frames(4)
        assertTurnsAround {
            back.startPredictiveBack(BackEvent(progress = 0f))
            back.back()
        }
    }

    @Test
    fun aGestureDuringThePushTakesThePageWhereItIs() = runPanels {
        open()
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
        assertEquals(0, count("list"))
        assertEquals(0, closes)
    }

    private fun ComposeUiTest.assertTurnsAround(press: () -> Unit) {
        val width = onRoot().fetchSemanticsNode().size.width
        var last = x("page")
        assertTrue(last > 0.02f * width && last < 0.9f * width, "not part way: $last")
        press()
        var frames = 0
        while (count("page") > 0) {
            frames(1)
            frames++
            assertEquals(1, count("list"), "frame $frames: nothing under the page")
            val page = if (count("page") > 0) x("page") else width.toFloat()
            assertTrue(page >= last - 1f && page - last < 0.25f * width, "frame $frames: from $last to $page")
            assertEquals(-0.25f * (width - page), x("list"), absoluteTolerance = 2f, message = "frame $frames: apart")
            last = page
        }
        assertTrue(frames <= 31, "longer than a pop: $frames frames")
        frames(60)
        assertEquals(1, closes)
        assertEquals(0f, x("list"))
    }

    @Test
    fun twoQuickBacksDuringThePushOfTheSecondLevelCloseBothPages() = runPanels {
        open()
        frames(60)
        openSecondLevel()
        frames(4)
        back.back()
        frames(2)
        back.back()
        frames(90)
        assertEquals(2, closes)
        assertEquals(0f, x("list"))
        assertEquals(0, count("page") + count("second level"))
    }

    private fun openSecondLevel() {
        panels.value = panels.value.copy(extra = Child.Created("second level", "second level"))
    }

    private fun assertDimmed(color: Color) = assertTrue(
        color.red < 0.99f && color.red > 0.7f && color.red == color.green,
        "the list is not dimmed: $color",
    )

    private fun open(page: String = "page") {
        panels.value = panels.value.copy(details = Child.Created(page, page))
    }

    private fun runPanels(
        direction: LayoutDirection = LayoutDirection.Ltr,
        reduceMotion: Boolean = false,
        inset: Boolean = false,
        test: ComposeUiTest.() -> Unit,
    ) = runComposeUiTest {
        mainClock.autoAdvance = false
        setContent {
            val hosts = rememberSaveableStateHolder()
            AppTheme(darkTheme = false, reduceMotion = reduceMotion) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.fillMaxSize().background(Color.Blue).padding(start = if (inset) INSET.dp else 0.dp)) {
                        if (hostShown) hosts.SaveableStateProvider("host") {
                            AppChildPanels(
                                panels = panels,
                                backHandler = back,
                                onBack = {
                                    closes++
                                    panels.value =
                                        if (panels.value.extra != null) panels.value.copy(extra = null)
                                        else panels.value.copy(details = null)
                                },
                                mainChild = {
                                    rememberSaveable { ++listsMade }
                                    Box(
                                        Modifier.fillMaxSize().testTag("list").background(Color.White)
                                            .clickable { listClicks++ },
                                    )
                                },
                                detailsChild = { Box(Modifier.fillMaxSize().testTag(it.instance).background(Color.Red)) },
                                extraChild = { Box(Modifier.fillMaxSize().testTag(it.instance).background(Color.Green)) },
                            )
                        }
                    }
                }
            }
        }
        frames(5)
        test()
    }

    private fun ComposeUiTest.frames(count: Int) = repeat(count) { mainClock.advanceTimeByFrame() }

    private fun ComposeUiTest.x(tag: String): Float = onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.x

    private fun ComposeUiTest.count(tag: String): Int = onAllNodesWithTag(tag).fetchSemanticsNodes().size

    /** The colour on screen [x] px from the left, half way down. */
    private fun ComposeUiTest.pixel(x: Int): Color =
        onRoot().captureToImage().toPixelMap().let { it[x, it.height / 2] }

    private companion object {
        const val INSET = 80
    }
}
