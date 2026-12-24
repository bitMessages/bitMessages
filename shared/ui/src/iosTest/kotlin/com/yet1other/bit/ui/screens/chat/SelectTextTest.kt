package com.yet1other.bit.ui.screens.chat

import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import com.yet1other.bit.feature.chat.sheet.text.PreviewSelectTextComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.ui.screens.chat.sheet.text.SelectTextBody
import kotlin.test.Test
import kotlin.test.assertEquals

/** B12: a long press selects a part of the text. The system's selection menu copies it, which a test cannot press. */
@OptIn(ExperimentalTestApi::class)
class SelectTextTest {

    @Test
    fun aLongPressSelectsTheWordUnderIt() = runComposeUiTest {
        lateinit var selection: SelectionState
        setContent {
            selection = rememberSelectionState()
            AppTheme(darkTheme = false) { SelectTextBody(PreviewSelectTextComponent("Lighthouse at noon"), selection) }
        }
        val text = onNodeWithText("Lighthouse at noon")
        text.performTouchInput { click(Offset(20f, center.y)) }
        waitForIdle()
        assertEquals("", selected(selection))

        text.performTouchInput { longClick(Offset(20f, center.y)) }
        waitForIdle()
        assertEquals("Lighthouse", selected(selection))
    }

    private fun selected(selection: SelectionState) = selection.selectedTexts.joinToString("") { it.text }
}
