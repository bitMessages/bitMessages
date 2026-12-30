package com.yet1other.bit.ui.screens.wipe

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.arkivanov.decompose.value.MutableValue
import com.yet1other.bit.feature.wipe.WipeComponent
import com.yet1other.bit.resources.AppTheme
import kotlin.test.Test

/**
 * C11 with "Also erase Saved messages" off: the body says that the voice notes there go anyway (ADR-052 amendment 1).
 */
@OptIn(ExperimentalTestApi::class)
class WipeSavedVoiceTextTest {

    @Test
    fun keepingSavedSaysItsVoiceNotesAreErased() = runComposeUiTest {
        setContent {
            AppTheme(darkTheme = false) { WipeContent(Component()) }
        }
        onNodeWithText("the voice messages in Saved messages", substring = true).assertExists()
        onNodeWithText("Text notes there usually stay on this phone", substring = true).assertExists()
    }

    private class Component : WipeComponent {
        override val model =
            MutableValue(WipeComponent.Model(WipeComponent.State.Ready, holdMillis = 3_000, keepsSaved = true))

        override fun onWindowFocusLost() = Unit

        override fun onHoldStarted() = Unit

        override fun onHoldReleased() = Unit

        override fun onCloseClicked() = Unit
    }
}
