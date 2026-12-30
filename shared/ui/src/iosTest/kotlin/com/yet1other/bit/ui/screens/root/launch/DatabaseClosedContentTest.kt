package com.yet1other.bit.ui.screens.root.launch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.value.MutableValue
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent.Model
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent.Why
import com.yet1other.bit.resources.AppTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** ADR-006 §6: what is said is true for the reason, and nobody is offered to erase what is fine. */
@OptIn(ExperimentalTestApi::class)
class DatabaseClosedContentTest {

    private val clicks = mutableListOf<String>()

    private fun test(why: Why, trying: Boolean = false, fontScale: Float = 1f, block: ComposeUiTest.() -> Unit) =
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                    AppTheme(darkTheme = false) {
                        Box(Modifier.size(320.dp, 480.dp)) { DatabaseClosedContent(Component(Model(why, trying))) }
                    }
                }
            }
            block()
        }

    @Test
    fun whatIsNotGivenNowOffersNoErase() =
        test(Why.NotNow) {
            onNodeWithText("right now", substring = true).assertIsDisplayed()
            onNodeWithText("still on this phone", substring = true).assertExists()
            onNodeWithText("Erase and start over").assertDoesNotExist()
            onNodeWithText("Try again").performScrollTo().performClick()
            assertEquals(listOf("try"), clicks)
        }

    @Test
    fun whatNobodyCanReadSaysThatItIsLostAndOffersBoth() =
        test(Why.Unreadable) {
            onNodeWithText("be opened on this phone", substring = true).assertIsDisplayed()
            onNodeWithText("be recovered", substring = true).assertExists()
            onNodeWithText("test version", substring = true).assertDoesNotExist()
            onNodeWithText("Try again").performScrollTo().performClick()
            onNodeWithText("Erase and start over").performScrollTo().performClick()
            assertEquals(listOf("try", "erase"), clicks)
        }

    @Test
    fun aDamagedDatabaseOffersATryAndSaysWhatAnEraseTakes() =
        test(Why.Damaged) {
            onNodeWithText("Some messages", substring = true).assertExists()
            onNodeWithText("restart the phone first", substring = true).assertExists()
            onNodeWithText("your identity are gone", substring = true).assertExists()
            onNodeWithText("Try again").performScrollTo().performClick()
            onNodeWithText("Erase and start over").performScrollTo().performClick()
            assertEquals(listOf("try", "erase"), clicks)
        }

    @Test
    fun withoutADatabaseNothingIsSaidAboutMessages() =
        test(Why.NotReady) {
            onNodeWithText("can’t start right now", substring = true).assertIsDisplayed()
            onNodeWithText("messages", substring = true).assertDoesNotExist()
            onNodeWithText("Erase and start over").assertDoesNotExist()
        }

    @Test
    fun aKeyThatDoesNotOpenAsksForARestartFirst() =
        test(Why.DamagedKey) {
            onNodeWithText("Restart the phone first", substring = true).assertExists()
            onNodeWithText("be recovered", substring = true).assertDoesNotExist()
            onNodeWithText("Try again").performScrollTo().performClick()
            onNodeWithText("Erase and start over").performScrollTo().performClick()
            assertEquals(listOf("try", "erase"), clicks)
        }

    @Test
    fun anOldDatabaseSaysWhereItIsFrom() =
        test(Why.OlderVersion) {
            onNodeWithText("older test version", substring = true).assertExists()
            onNodeWithText("Erase and start over").assertExists()
        }

    @Test
    fun whileATryRunsNothingElseCanBeAskedFor() =
        test(Why.Unreadable, trying = true) {
            onNodeWithText("Trying…").assertIsNotEnabled()
            onNodeWithText("Erase and start over").assertIsNotEnabled()
        }

    @Test
    fun withLargeTextBothButtonsCanBeReached() =
        test(Why.Unreadable, fontScale = 2f) {
            onNodeWithText("Try again").performScrollTo().assertIsDisplayed()
            onNodeWithText("Erase and start over").performScrollTo().assertIsDisplayed()
        }

    private inner class Component(model: Model) : DatabaseClosedComponent {
        override val model = MutableValue(model)

        override fun onTryAgainClicked() {
            clicks += "try"
        }

        override fun onEraseClicked() {
            clicks += "erase"
        }
    }
}
