package com.yet1other.bit.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.essenty.backhandler.BackDispatcher
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * iPhone Duo, open: the window is 951 dp wide and the system keeps a column at its right edge. On two panes only the
 * page touches that edge; the list left the column's width empty at its own right side, 115 of its 380 dp.
 */
@OptIn(ExperimentalTestApi::class)
class PaneInsetsTest {

    @Test
    fun onTwoPanesTheListKeepsClearOfTheStartOnlyAndThePageOfTheEndOnly() =
        panes(ChildPanelsMode.DUAL, page = true) {
            assertEquals(START to LIST_WIDTH, sides(LIST))
            assertEquals(LIST_WIDTH to WIDTH - END, sides(PAGE))
        }

    @Test
    fun thePlaceholderIsInThePlaceOfThePage() =
        panes(ChildPanelsMode.DUAL, page = false) {
            assertEquals(START to LIST_WIDTH, sides(LIST))
            assertEquals(LIST_WIDTH to WIDTH - END, sides(PLACEHOLDER))
        }

    @Test
    fun onOnePaneTheListAndThePageKeepClearOfBothSides() {
        panes(ChildPanelsMode.SINGLE, page = false) { assertEquals(START to WIDTH - END, sides(LIST)) }
        panes(ChildPanelsMode.SINGLE, page = true) { assertEquals(START to WIDTH - END, sides(PAGE)) }
    }

    private fun panes(mode: ChildPanelsMode, page: Boolean, check: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(size = Size(WIDTH, 670f), density = Density(1f)) {
            val panels =
                MutableValue(
                    ChildPanels<Any, Any, Any, Any, Any, Any>(
                        main = Child.Created("list", "list"),
                        details = if (page) Child.Created("page", "page") else null,
                        mode = mode,
                    ),
                )
            setContent {
                AppChildPanels(
                    panels = panels,
                    backHandler = BackDispatcher(),
                    onBack = {},
                    mainChild = { Screen(LIST) },
                    detailsChild = { Screen(PAGE) },
                    secondPanelPlaceholder = { Screen(PLACEHOLDER) },
                )
            }
            waitForIdle()
            check()
        }

    /** As the app's screens: each keeps its content clear of the window's insets by itself. */
    @Composable
    private fun Screen(tag: String) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets(left = START.toInt(), right = END.toInt()))) {
            Box(Modifier.fillMaxSize().testTag(tag))
        }
    }

    private fun SkikoComposeUiTest.sides(tag: String): Pair<Float, Float> =
        onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.let { it.left to it.right }

    private companion object {
        const val WIDTH = 950f
        const val LIST_WIDTH = 380f
        const val START = 20f
        const val END = 115f
        const val LIST = "list"
        const val PAGE = "page"
        const val PLACEHOLDER = "placeholder"
    }
}
