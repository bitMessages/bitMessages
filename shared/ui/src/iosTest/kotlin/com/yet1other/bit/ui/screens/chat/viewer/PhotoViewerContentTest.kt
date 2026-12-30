package com.yet1other.bit.ui.screens.chat.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.chat.viewer.PreviewPhotoViewerComponent
import com.yet1other.bit.resources.AppTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The preview's photos: a, b with a caption (shown first), c. */
@OptIn(ExperimentalTestApi::class)
class PhotoViewerContentTest {

    private var closed = 0
    private val component = PreviewPhotoViewerComponent(onClosed = { closed++ })

    private fun ComposeUiTest.show() {
        setContent {
            AppTheme(darkTheme = false, reduceMotion = true) {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    Box(Modifier.requiredSize(360.dp, 700.dp)) { PhotoViewerContent(component) }
                }
            }
        }
        waitForIdle()
    }

    private val shown
        get() = component.model.value.current.value

    @Test
    fun aSwipeGoesToTheNextPhotoAndItsCaptionLeaves() = runComposeUiTest {
        show()
        onNode(hasText("Water point", substring = true)).assertExists()

        onRoot().performTouchInput { swipeLeft() }
        waitForIdle()

        assertEquals("c", shown)
        onNode(hasText("Water point", substring = true)).assertDoesNotExist()
        onRoot().performTouchInput { swipeRight() }
        waitForIdle()
        assertEquals("b", shown)
    }

    @Test
    fun aZoomedPhotoMovesUnderTheFingerAndDoesNotSwipe() = runComposeUiTest {
        show()

        onRoot().performTouchInput { doubleClick(Offset(100f, 350f)) }
        waitForIdle()
        onRoot().performTouchInput { swipeLeft() }
        waitForIdle()
        assertEquals("b", shown)

        onRoot().performTouchInput { doubleClick(Offset(100f, 350f)) }
        waitForIdle()
        onRoot().performTouchInput { swipeLeft() }
        waitForIdle()
        assertEquals("c", shown)
    }

    @Test
    fun aTapHidesTheButtonsAndTheNextOneShowsThem() = runComposeUiTest {
        show()

        onRoot().performTouchInput { click(Offset(180f, 350f)) }
        waitUntil { onAllNodes(hasContentDescription("Close viewer")).fetchSemanticsNodes().isEmpty() }
        onRoot().performTouchInput { click(Offset(180f, 350f)) }
        waitUntil { onAllNodes(hasContentDescription("Close viewer")).fetchSemanticsNodes().isNotEmpty() }

        onNode(hasContentDescription("Close viewer")).performClick()
        assertEquals(1, closed)
    }
}
