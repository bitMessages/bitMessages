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
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackEvent
import com.yet1other.bit.resources.AppTheme
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the page transition draws and blocks, on plain coloured pages: a white list under a red page. */
@OptIn(ExperimentalTestApi::class)
class AppChildPanelsTest {

    private val panels =
        MutableValue(
            ChildPanels<String, String, String, String, String, String>(main = Child.Created("list", "list")),
        )
    private val back = BackDispatcher()
    private var listClicks = 0
    private var closes = 0
    private val places = PagePlaces()

    /** What is under the host: the tab, a page below, the system. */
    private var outerBacks = 0
    private val outer = BackCallback { outerBacks++ }

    /** The component's own, as Decompose's childPanels registers it. */
    private val component = BackCallback(isEnabled = false) { close() }

    /** Closes that came with no page open: a press that belonged to [outer]. */
    private var emptyCloses = 0
    private var hostShown by mutableStateOf(true)

    /** Counts the lists that started without a saved state. */
    private var listsMade = 0

    /** Counts the "second" pages that started without a saved state. */
    private var pagesMade = 0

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
    fun rightToLeftMirrorsThePushAndTheGesture() =
        runPanels(LayoutDirection.Rtl) {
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
    fun aMovingPageStaysInsideThePanels() =
        runPanels(inset = true) {
            open()
            frames(3)
            val edge = (INSET * density.density).toInt()
            assertTrue(x("list") < edge - 2)
            assertEquals(Color.Blue, pixel(edge - 2))
        }

    @Test
    fun reduceMotionCrossfadesOverTheListInPlace() =
        runPanels(reduceMotion = true) {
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
        var last = places.x("page")
        assertTrue(last > 0.02f * width && last < 0.9f * width, "not part way: $last")
        press()
        var frames = 0
        while (places.isShown("page")) {
            frames(1)
            frames++
            assertTrue(places.isShown("list"), "frame $frames: nothing under the page")
            val page = if (places.isShown("page")) places.x("page") else width.toFloat()
            assertTrue(page >= last - 1f && page - last < 0.25f * width, "frame $frames: from $last to $page")
            assertEquals(
                -0.25f * (width - page),
                places.x("list"),
                absoluteTolerance = 2f,
                message = "frame $frames: apart",
            )
            last = page
        }
        assertTrue(frames <= 31, "longer than a pop: $frames frames")
        frames(60)
        assertEquals(1, closes)
        assertEquals(0f, x("list"))
    }

    /** The page between is still coming back when it has to leave: it goes on from where it is. */
    @Test
    fun aQuickSecondBackFromTwoLevelsDeepHasNoJump() = runPanels {
        open()
        frames(60)
        openSecondLevel()
        frames(60)
        back.back()
        frames(6)
        val before = pixel(2)
        assertTrue(before.red < 0.95f, "the page is back already: $before")
        back.back()
        frames(1)
        val after = pixel(2)
        assertTrue(after.red - before.red < 0.08f, "the dim jumps from $before to $after")
        repeat(35) {
            assertEquals(1, count("list"))
            frames(1)
        }
        assertEquals(2, closes)
        assertEquals(0f, x("list"))
        assertEquals(Color.White, pixel(10))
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

    /**
     * The first page is still a picture on its way out when the second Back comes; the pages leave one after the other.
     */
    @Test
    fun twoQuickBacksDuringThePushOfTheSecondLevelLeaveNoGap() = runPanels {
        for (between in listOf(0, 1, 4, 8, 12)) {
            closes = 0
            open()
            frames(60)
            openSecondLevel()
            frames(4)
            back.back()
            frames(between)
            back.back()
            repeat(100) { frame ->
                frames(1)
                assertNoGap("$between frames between, frame $frame")
            }
            assertEquals(2, closes)
            assertEquals(0f, x("list"))
            assertEquals(listOf("list"), pagesOnScreen(), "$between frames between")
        }
    }

    @Test
    fun aQuickBackAfterAFinishedGestureLeavesNoGap() = runPanels {
        open()
        frames(60)
        openSecondLevel()
        frames(60)
        back.startPredictiveBack(BackEvent(progress = 0f))
        back.progressPredictiveBack(BackEvent(progress = 0.5f))
        frames(2)
        back.back()
        frames(3)
        back.back()
        repeat(100) { frame ->
            frames(1)
            assertNoGap("frame $frame")
        }
        assertEquals(2, closes)
        assertEquals(listOf("list"), pagesOnScreen())
    }

    /** A recreation gives the page its state by its place in the composition. */
    @Test
    fun aPageThatReplacedAnotherDuringItsPushKeepsItsSavedState() = runPanels {
        open()
        frames(5)
        open("second")
        frames(60)
        assertEquals(1, pagesMade)
        hostShown = false
        frames(3)
        hostShown = true
        frames(3)
        assertEquals(1, count("second"))
        assertEquals(1, pagesMade, "the page lost its saved state")
    }

    /** Decompose replaces its callback after the first frame of a page. */
    @Test
    fun backInTheFirstFramesOfAPageClosesIt() = runPanels {
        for (count in 1..5) {
            closes = 0
            listClicks = 0
            open()
            frames(count)
            back.back()
            frames(120)
            assertEquals(1, closes, "after $count frames")
            assertEquals(0f, x("list"), "after $count frames")
            onRoot().performTouchInput { click(Offset(20f, 20f)) }
            frames(2)
            assertEquals(1, listClicks, "after $count frames the list is dead")
        }
    }

    @Test
    fun backAfterAPageWasReplacedDuringItsPushClosesTheNewOne() = runPanels {
        for (count in listOf(1, 5, 20, 29, 32)) {
            closes = 0
            open()
            frames(count)
            open("second")
            frames(5)
            back.back()
            frames(120)
            assertEquals(1, closes, "replaced after $count frames")
            assertEquals(0, count("page") + count("second"))
            assertEquals(0f, x("list"), "replaced after $count frames")

            open()
            frames(60)
            back.back()
            frames(120)
            assertEquals(2, closes, "Back is dead after a replacement at $count frames")
        }
    }

    /** Every frame has a page or the list in it, up to the edge: nothing but them is ever on screen. */
    @Test
    fun backAfterAPageWasReplacedDuringItsPushLeavesNoBlankFrame() = runPanels {
        for (count in listOf(1, 5, 20, 29, 32)) {
            open()
            frames(count)
            open("second")
            frames(5)
            back.back()
            repeat(60) { frame ->
                frames(1)
                val shown = listOf("list", "page", "second").filter(places::isShown)
                val width = onRoot().fetchSemanticsNode().size.width
                assertTrue(
                    shown.any { places.x(it) < width - 1f },
                    "replaced after $count frames, frame $frame after Back: $shown",
                )
                for (x in listOf(2, width / 2, width - 3)) {
                    val pixel = pixel(x)
                    assertTrue(
                        pixel != Color.Blue,
                        "replaced after $count frames, frame $frame after Back: a hole at $x of $width",
                    )
                }
            }
            frames(60)
            assertEquals(0f, x("list"))
        }
    }

    @Test
    fun theSecondQuickBackGoesToWhatIsUnderTheHost() = runPanels {
        for (between in listOf(0, 1, 2, 10)) {
            closes = 0
            outerBacks = 0
            open()
            frames(4)
            back.back()
            frames(between)
            back.back()
            frames(120)
            assertEquals(1, closes, "$between frames between")
            assertEquals(1, outerBacks, "$between frames between")
            assertEquals(0f, x("list"))
        }
    }

    @Test
    fun aBackAfterAFinishedGestureIsNotLost() = runPanels {
        open()
        frames(60)
        back.startPredictiveBack(BackEvent(progress = 0f))
        back.progressPredictiveBack(BackEvent(progress = 0.5f))
        frames(2)
        back.back()
        frames(3)
        back.back()
        frames(120)
        assertEquals(1, closes)
        assertEquals(1, outerBacks)
        assertEquals(0f, x("list"))
    }

    /** Opens, replacements, presses and gestures at any moment; then Back has to close exactly the top page. */
    @Test
    fun afterAnyMixOfStepsBackClosesTheTopPage() = runPanels {
        val random = Random(20261222)
        repeat(25) { run ->
            closes = 0
            outerBacks = 0
            var presses = 0
            val steps = mutableListOf<String>()
            repeat(12) {
                val step = random.nextInt(7)
                when (step) {
                    // A tap opens a page only when nothing moves; a page can take the place of another at any time.
                    0,
                    1 -> {
                        if (panels.value.details == null) frames(60)
                        open(if (random.nextBoolean()) "page" else "second")
                    }
                    2 ->
                        if (panels.value.details != null) {
                            frames(60)
                            openSecondLevel()
                        }
                    3,
                    4 -> {
                        back.back()
                        presses++
                    }
                    else -> {
                        back.startPredictiveBack(BackEvent(progress = 0f))
                        back.progressPredictiveBack(BackEvent(progress = 0.3f))
                        frames(random.nextInt(4))
                        if (step == 5) {
                            back.back()
                            presses++
                        } else back.cancelPredictiveBack()
                    }
                }
                val wait = random.nextInt(40)
                steps += "$step+$wait"
                frames(wait)
            }
            frames(150)
            assertEquals(presses, closes + outerBacks, "run $run, a press is lost: $steps")
            assertEquals(0, emptyCloses, "run $run, a press closed nothing: $steps")
            assertShown("run $run: $steps")
            while (panels.value.details != null) {
                val before = closes
                back.back()
                frames(120)
                assertEquals(before + 1, closes, "run $run: $steps")
                assertShown("run $run, after Back: $steps")
            }
        }
    }

    /**
     * A notification opens a page while a Back still moves the ones before it. Decompose's stacks end that move at
     * different times: the list left before the new page came, and the screen beside it was empty.
     */
    @Test fun aPageOpenedWhileABackStillMovesLeavesNoGap() = openedDuringABack(reduceMotion = false)

    @Test fun aPageOpenedWhileABackStillMovesLeavesNoGapWithReducedMotion() = openedDuringABack(reduceMotion = true)

    private fun openedDuringABack(reduceMotion: Boolean) =
        runPanels(reduceMotion = reduceMotion) {
            for (from in Back.entries) for ((wait, deep) in listOf(1 to false, 9 to false, 9 to true, 25 to false)) {
                val case = "$from, opened after $wait frames, two levels $deep"
                panels.value = panels.value.copy(details = null, extra = null)
                frames(80)
                from.leave(this@AppChildPanelsTest, this)
                frames(wait)
                open("second")
                if (deep) {
                    frames(2)
                    openSecondLevel()
                }
                repeat(80) { frame ->
                    frames(1)
                    assertNoGap("$case, frame $frame")
                }
                val pages = if (deep) listOf("second level", "second") else listOf("second")
                assertEquals(pages.take(1), pagesOnScreen(), case)
                // Back still closes exactly the page on top.
                pages.indices.forEach { i ->
                    closes = 0
                    back.back()
                    frames(80)
                    assertEquals(1, closes, case)
                    assertEquals(listOf(pages.getOrElse(i + 1) { "list" }), pagesOnScreen(), case)
                }
            }
        }

    /** The ways a page leaves. */
    private enum class Back(val leave: AppChildPanelsTest.(ComposeUiTest) -> Unit) {
        Press({
            it.run {
                open()
                frames(60)
                back.back()
            }
        }),
        DuringThePush({
            it.run {
                open()
                frames(4)
                back.back()
            }
        }),
        AfterAGesture({
            it.run {
                open()
                frames(60)
                back.startPredictiveBack(BackEvent(progress = 0f))
                back.progressPredictiveBack(BackEvent(progress = 0.5f))
                frames(2)
                back.back()
            }
        }),
        TwoLevels({
            it.run {
                open()
                frames(60)
                openSecondLevel()
                frames(60)
                back.back()
                frames(3)
                back.back()
            }
        }),
        TwoLevelsDuringThePush({
            it.run {
                open()
                frames(60)
                openSecondLevel()
                frames(4)
                back.back()
                frames(3)
                back.back()
            }
        }),
    }

    /** The same chat again: its key is the one that just left, its component is new. */
    @Test
    fun theSamePageOpenedAgainWhileItLeavesIsShown() = runPanels {
        for (duringThePush in listOf(false, true)) for (wait in listOf(1, 4, 15)) {
            val case = "again after $wait frames, during the push $duringThePush"
            open()
            frames(if (duringThePush) 4 else 60)
            back.back()
            frames(wait)
            panels.value = panels.value.copy(details = Child.Created(configuration = "page", instance = "second"))
            repeat(80) { frame ->
                frames(1)
                assertNoGap("$case, frame $frame")
            }
            assertEquals(1, count("second"), case)
            assertEquals(listOf("second"), pagesOnScreen(), case)
            back.back()
            frames(80)
            assertEquals(listOf("list"), pagesOnScreen(), case)
        }
    }

    private fun pagesOnScreen() = listOf("list", "page", "second", "second level").filter(places::isShown)

    /** The pages on screen cover it from edge to edge. */
    private fun ComposeUiTest.assertNoGap(message: String) {
        val width = onRoot().fetchSemanticsNode().size.width
        val shown = pagesOnScreen()
        var covered = 0f
        shown.map(places::x).sorted().forEach { x -> if (x <= covered + 1f) covered = maxOf(covered, x + width) }
        assertTrue(
            covered >= width - 1f,
            "$message: covered to $covered of $width by ${shown.map { it to places.x(it) }}",
        )
    }

    private fun ComposeUiTest.assertShown(message: String) {
        val top = (panels.value.extra ?: panels.value.details ?: panels.value.main).instance as String
        assertEquals(1, count(top), message)
        assertEquals(0f, x(top), message)
    }

    private fun close() {
        closes++
        val open = panels.value
        if (open.details == null) emptyCloses++
        panels.value = if (open.extra != null) open.copy(extra = null) else open.copy(details = null)
    }

    private fun openSecondLevel() {
        panels.value = panels.value.copy(extra = Child.Created("second level", "second level"))
    }

    private fun assertDimmed(color: Color) =
        assertTrue(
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
        back.register(outer)
        back.register(component)
        panels.subscribe { component.isEnabled = it.details != null }
        setContent {
            val hosts = rememberSaveableStateHolder()
            AppTheme(darkTheme = false, reduceMotion = reduceMotion) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.fillMaxSize().background(Color.Blue).padding(start = if (inset) INSET.dp else 0.dp)) {
                        if (hostShown)
                            hosts.SaveableStateProvider("host") {
                                AppChildPanels(
                                    panels = panels,
                                    backHandler = back,
                                    onBack = ::close,
                                    mainChild = {
                                        rememberSaveable { ++listsMade }
                                        Box(
                                            Modifier.fillMaxSize()
                                                .then(places.page("list"))
                                                .background(Color.White)
                                                .clickable { listClicks++ },
                                        )
                                    },
                                    detailsChild = {
                                        if (it.instance == "second") rememberSaveable { ++pagesMade }
                                        Box(Modifier.fillMaxSize().then(places.page(it.instance)).background(Color.Red))
                                    },
                                    extraChild = {
                                        Box(
                                            Modifier.fillMaxSize()
                                                .then(places.page(it.instance))
                                                .background(Color.Green),
                                        )
                                    },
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
    private fun ComposeUiTest.pixel(x: Int): Color = onRoot().captureToImage().toPixelMap().let { it[x, it.height / 2] }

    private companion object {
        const val INSET = 80
    }
}
