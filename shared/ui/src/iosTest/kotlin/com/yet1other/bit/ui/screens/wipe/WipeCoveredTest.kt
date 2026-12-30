package com.yet1other.bit.ui.screens.wipe

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import com.arkivanov.decompose.value.MutableValue
import com.yet1other.bit.feature.wipe.WipeComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.ui.common.LocalTouchCover
import kotlin.test.Test
import kotlin.test.assertEquals

/** C11 under another app's window: the hold button takes no touch, everything else works. */
@OptIn(ExperimentalTestApi::class)
class WipeCoveredTest {

    private var covered = false
    private val calls = mutableListOf<String>()

    @Test
    fun anOrdinaryTouchHoldsUntilItIsLifted() = runWipe {
        button().performTouchInput { down(center) }
        button().performTouchInput { moveBy(Offset(2f, 0f)) }
        assertEquals(listOf("start"), calls)
        button().performTouchInput { up() }
        assertEquals(listOf("start", "release"), calls)
        line().assertDoesNotExist()
    }

    @Test
    fun aCoveredTouchStartsNoHoldAndSaysWhy() = runWipe {
        covered = true
        button().performTouchInput { down(center) }
        button().performTouchInput { moveBy(Offset(2f, 0f)) }
        line().assertExists()
        // The window goes while the finger stays: that touch began under it and does not count.
        covered = false
        button().performTouchInput { moveBy(Offset(2f, 0f)) }
        button().performTouchInput { up() }
        assertEquals(emptyList(), calls)

        button().performTouchInput { down(center) }
        assertEquals(listOf("start"), calls)
        line().assertDoesNotExist()
        button().performTouchInput { up() }
    }

    @Test
    fun aWindowThatComesOverTheButtonReleasesTheHold() = runWipe {
        button().performTouchInput { down(center) }
        covered = true
        button().performTouchInput { moveBy(Offset(2f, 0f)) }
        assertEquals(listOf("start", "release"), calls)
        line().assertExists()
        covered = false
        button().performTouchInput { moveBy(Offset(2f, 0f)) }
        button().performTouchInput { up() }
        assertEquals(listOf("start", "release"), calls)
    }

    @Test
    fun cancelAndCloseWorkUnderAWindow() = runWipe {
        covered = true
        onNodeWithText("Cancel").performClick()
        onNodeWithContentDescription("Close without erasing").performClick()
        assertEquals(listOf("close", "close"), calls)
    }

    @Test
    fun aKeyHoldsUnderAWindow() = runWipe {
        covered = true
        // Close, then the hold button.
        onRoot().performKeyInput { repeat(2) { pressKey(Key.Tab) } }
        onRoot().performKeyInput {
            keyDown(Key.Enter)
            keyUp(Key.Enter)
        }
        assertEquals(listOf("start", "release"), calls)
    }

    private fun runWipe(test: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent {
            AppTheme(darkTheme = false) {
                CompositionLocalProvider(LocalTouchCover provides { covered }) { WipeContent(Component()) }
            }
        }
        test()
    }

    private fun ComposeUiTest.button() =
        onNode(hasContentDescription("Erase", substring = true) and !hasContentDescription("Close without erasing"))

    private fun ComposeUiTest.line() = onNodeWithText("Another app covers the screen. Close it to erase.")

    private inner class Component : WipeComponent {
        override val model = MutableValue(WipeComponent.Model(WipeComponent.State.Ready, holdMillis = 3_000))

        override fun onWindowFocusLost() = Unit

        override fun onHoldStarted() {
            calls += "start"
        }

        override fun onHoldReleased() {
            calls += "release"
        }

        override fun onCloseClicked() {
            calls += "close"
        }
    }
}
