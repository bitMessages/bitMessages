package com.yet1other.bit.ui.screens.root

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import com.yet1other.bit.feature.root.main.RootComponent.Child
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.waiting_blocked
import com.yet1other.bit.resources.waiting_failed
import com.yet1other.bit.ui.screens.root.main.Waiting
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

/**
 * Only a locked phone is told to unlock; keys that cannot be read ask for a restart; before that the screen is empty.
 */
@OptIn(ExperimentalTestApi::class)
class WaitingTextTest {

    @Test
    fun eachReasonHasItsOwnText() = runComposeUiTest {
        val locked = runBlocking { getString(Res.string.waiting_blocked) }
        val failed = runBlocking { getString(Res.string.waiting_failed) }
        var state by mutableStateOf(Child.Waiting(blocked = false))
        setContent { AppTheme(darkTheme = false) { Waiting(state) } }
        onNodeWithText(locked).assertDoesNotExist()
        onNodeWithText(failed).assertDoesNotExist()

        state = Child.Waiting(blocked = true)
        waitForIdle()
        onNodeWithText(locked).assertExists()
        onNodeWithText(failed).assertDoesNotExist()

        state = Child.Waiting(blocked = true, failed = true)
        waitForIdle()
        onNodeWithText(failed).assertExists()
        onNodeWithText(locked).assertDoesNotExist()
    }
}
