package com.yet1other.bit.ui.screens.wipe

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.arkivanov.decompose.value.MutableValue
import com.yet1other.bit.feature.wipe.WipeComponent
import com.yet1other.bit.resources.AppTheme
import kotlin.test.Test

/** After the countdown of the title C11 shows that it erases, not "Erase everything?" with its hold button. */
@OptIn(ExperimentalTestApi::class)
class WipeErasingWithoutHoldTest {

    @Test
    fun anEraseWithNoHoldShowsNoQuestionAndNoButton() = runComposeUiTest {
        setContent {
            AppTheme(darkTheme = false) { WipeContent(Component()) }
        }
        onNodeWithContentDescription("Wipe hold progress").assertExists()
        onNodeWithText("Erase everything?").assertDoesNotExist()
        onNodeWithText("Cancel").assertDoesNotExist()
        onNodeWithContentDescription("Erase all data", substring = true).assertDoesNotExist()
        onNodeWithContentDescription("Close without erasing").assertDoesNotExist()
    }

    private class Component : WipeComponent {
        override val model =
            MutableValue(WipeComponent.Model(WipeComponent.State.Erasing, holdMillis = 3_000, asks = false))

        override fun onWindowFocusLost() = Unit

        override fun onHoldStarted() = Unit

        override fun onHoldReleased() = Unit

        override fun onCloseClicked() = Unit
    }
}
