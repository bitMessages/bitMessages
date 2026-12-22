package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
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
        ChildPanels<String, String, String, String, Nothing, Nothing>(main = Child.Created("list", "list")),
    )
    private val back = BackDispatcher()
    private var listClicks = 0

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

    private fun assertDimmed(color: Color) = assertTrue(
        color.red < 0.99f && color.red > 0.7f && color.red == color.green,
        "the list is not dimmed: $color",
    )

    private fun open() {
        panels.value = panels.value.copy(details = Child.Created("page", "page"))
    }

    private fun runPanels(
        direction: LayoutDirection = LayoutDirection.Ltr,
        reduceMotion: Boolean = false,
        inset: Boolean = false,
        test: ComposeUiTest.() -> Unit,
    ) = runComposeUiTest {
        mainClock.autoAdvance = false
        setContent {
            AppTheme(darkTheme = false, reduceMotion = reduceMotion) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.fillMaxSize().background(Color.Blue).padding(start = if (inset) INSET.dp else 0.dp)) {
                        AppChildPanels(
                            panels = panels,
                            backHandler = back,
                            onBack = { panels.value = panels.value.copy(details = null) },
                            mainChild = {
                                Box(
                                    Modifier.fillMaxSize().testTag("list").background(Color.White)
                                        .clickable { listClicks++ },
                                )
                            },
                            detailsChild = { Box(Modifier.fillMaxSize().testTag("page").background(Color.Red)) },
                        )
                    }
                }
            }
        }
        frames(5)
        test()
    }

    private fun ComposeUiTest.frames(count: Int) = repeat(count) { mainClock.advanceTimeByFrame() }

    private fun ComposeUiTest.x(tag: String): Float = onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.x

    /** The colour on screen [x] px from the left, half way down. */
    private fun ComposeUiTest.pixel(x: Int): Color =
        onRoot().captureToImage().toPixelMap().let { it[x, it.height / 2] }

    private companion object {
        const val INSET = 80
    }
}
