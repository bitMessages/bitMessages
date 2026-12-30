package com.yet1other.bit.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.yet1other.bit.resources.AppTheme
import dev.chrisbanes.haze.rememberHazeState
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The tab bar: its drags, and the name over the lens, with the search field above the tabs. */
@OptIn(ExperimentalTestApi::class)
class FloatingTabBarTest {

    private var selected by mutableIntStateOf(0)
    private val picks = mutableListOf<Int>()
    private var bubbleColor = Color.Unspecified

    private fun ComposeUiTest.show(fontScale: Float = 1f) {
        mainClock.autoAdvance = false
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                AppTheme(darkTheme = false) {
                    bubbleColor = MaterialTheme.colorScheme.inverseSurface
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        FloatingTabBar(
                            tabs =
                                NAMES.map {
                                    FloatingTabItem(
                                        it,
                                        it,
                                        TabIconMotion.entries.first(),
                                        outline = null,
                                        filled = null,
                                    )
                                },
                            selectedIndex = selected,
                            onSelect = {
                                picks += it
                                selected = it
                            },
                            state = rememberFloatingTabBarState(),
                            hazeState = rememberHazeState(),
                            search =
                                BarSearch(
                                    open = false,
                                    query = "",
                                    placeholder = "Search",
                                    backProgress = 0f,
                                    onOpen = {},
                                    onQueryChange = {},
                                    onClose = {},
                                    onSubmit = {},
                                ),
                        )
                    }
                }
            }
        }
        frames(60)
    }

    private fun ComposeUiTest.frames(count: Int) = repeat(count) { mainClock.advanceTimeByFrame() }

    private fun ComposeUiTest.tab(index: Int): Rect =
        onNodeWithContentDescription(NAMES[index]).fetchSemanticsNode().boundsInRoot

    /**
     * The bubble over [tab]: the area of its color that holds the first such pixel above the tab's middle. The glass of
     * the search field runs through many tones without a blur, the bubble's too, so the color alone is not enough.
     */
    private fun ComposeUiTest.bubble(tab: Rect): Rect {
        val pixels = onRoot().captureToImage().toPixelMap()
        val x = tab.center.x.toInt()
        val start = (tab.top.toInt() downTo 0).firstOrNull { y -> pixels[x, y].isNear(bubbleColor) }
        val open = ArrayDeque(listOf(x to checkNotNull(start) { "no bubble over $tab" }))
        val seen = open.toMutableSet()
        while (open.isNotEmpty()) {
            val (px, py) = open.removeFirst()
            for (next in listOf(px - 1 to py, px + 1 to py, px to py - 1, px to py + 1)) {
                val (nx, ny) = next
                if (nx !in 0 until pixels.width || ny !in 0 until pixels.height || next in seen) continue
                if (!pixels[nx, ny].isNear(bubbleColor)) continue
                seen += next
                open += next
            }
        }
        return Rect(
            left = seen.minOf { it.first }.toFloat(),
            top = seen.minOf { it.second }.toFloat(),
            right = seen.maxOf { it.first } + 1f,
            bottom = seen.maxOf { it.second } + 1f,
        )
    }

    private fun Color.isNear(other: Color) =
        abs(red - other.red) < 0.005f && abs(green - other.green) < 0.005f && abs(blue - other.blue) < 0.005f

    /**
     * The search field is 48 dp tall and 8 dp over the bar, just where the bubble stands: 32 dp tall, 10 dp over the
     * lens.
     */
    @Test
    fun theNameStandsWholeOverTheSearchField() =
        runSkikoComposeUiTest(size = Size(412f, 700f)) {
            show()
            val held = tab(1)
            onRoot().performTouchInput { down(held.center) }
            frames(90)

            val bubble = bubble(held)
            assertEquals(32f, bubble.height, 1f, "$bubble")
            assertEquals(held.center.x, bubble.center.x, 1f, "$bubble over $held")
            assertTrue(bubble.bottom < held.top, "$bubble over $held")
            onRoot().performTouchInput { up() }
        }

    @Test
    fun theNamesOfTheFirstAndTheLastTabStayOnTheScreen() {
        for (index in listOf(0, NAMES.lastIndex)) runSkikoComposeUiTest(size = Size(320f, 700f)) {
            show(fontScale = 2f)
            val held = tab(index)
            onRoot().performTouchInput { down(held.center) }
            frames(90)

            val bubble = bubble(held)
            assertTrue(bubble.left >= 7f && bubble.right <= 313f, "tab $index: $bubble")
            onRoot().performTouchInput { up() }
        }
    }

    /** Down, across the bar and up within a few frames. [lift] false leaves the finger on the bar. */
    private fun ComposeUiTest.drag(from: Int, to: Int, lift: Boolean = true) {
        val start = tab(from).center
        val end = tab(to).center
        onRoot().performTouchInput { down(start) }
        for (step in 1..3) {
            onRoot().performTouchInput { moveTo(start + (end - start) * (step / 3f), delayMillis = 8) }
            frames(1)
        }
        if (lift) onRoot().performTouchInput { up() }
    }

    @Test
    fun aFastDragSwitchesTheTabAtTheLift() =
        runSkikoComposeUiTest(size = Size(412f, 700f)) {
            show()
            drag(from = 0, to = 2)
            frames(1)
            assertEquals(listOf(2), picks)

            frames(120)
            assertEquals(listOf(2), picks, "nothing more once the pill has settled")
        }

    @Test
    fun fastDragsWithoutAPauseEachSwitchTheTab() =
        runSkikoComposeUiTest(size = Size(412f, 700f)) {
            show()
            drag(from = 0, to = 2)
            drag(from = 2, to = 1)
            drag(from = 1, to = 3)
            frames(120)

            assertEquals(listOf(2, 1, 3), picks)
        }

    /** Both touches may come before the next frame: the phone queues them while a tab opens for the first time. */
    @Test
    fun aTapWhileThePillSettlesSwitchesToo() =
        runSkikoComposeUiTest(size = Size(412f, 700f)) {
            show()
            drag(from = 0, to = 2)
            val first = tab(0)
            onRoot().performTouchInput { down(first.center) }
            onRoot().performTouchInput { up() }
            frames(120)

            assertEquals(listOf(2, 0), picks)
            assertEquals(0, selected)
        }

    @Test
    fun aCancelledDragKeepsTheTab() =
        runSkikoComposeUiTest(size = Size(412f, 700f)) {
            show()
            drag(from = 0, to = 2, lift = false)
            onRoot().performTouchInput { cancel() }
            frames(120)
            assertEquals(emptyList(), picks)

            drag(from = 0, to = 1)
            frames(120)
            assertEquals(listOf(1), picks, "the next drag works")
        }

    private companion object {
        val NAMES = listOf("Conversations", "Folks", "Waiting", "Preferences")
    }
}
