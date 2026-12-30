package com.yet1other.bit.ui.screens.verify.scan

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Density
import com.yet1other.bit.feature.verify.scan.PreviewScanCodeComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Camera
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Output
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.ScanResult
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent.Step
import com.yet1other.bit.resources.AppTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ScanCodeContentTest {

    private fun show(
        step: Step,
        known: Boolean = false,
        outputs: MutableList<Output> = mutableListOf(),
        fontScale: Float = 1f,
        check: ComposeUiTest.() -> Unit,
    ) = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                AppTheme(darkTheme = false) { ScanCodeContent(PreviewScanCodeComponent(step, known) { outputs += it }) }
            }
        }
        check()
    }

    @Test
    fun eachStateOfTheCameraSaysWhatToDo() {
        val texts =
            mapOf(
                Camera.Asking to "Point the camera at your friend\u2019s QR code.",
                Camera.Refused to "Camera access is off",
                Camera.Missing to "This phone has no camera",
                Camera.Failed to "The camera does not open.",
            )
        for ((camera, text) in texts) show(Step.Scan(camera)) { onNodeWithText(text, substring = true).assertExists() }
    }

    @Test
    fun theWaitShowsWhoItIsAndTheCodeAlsoAtLargeText() =
        show(PreviewScanCodeComponent.WAITING, known = true, fontScale = 2f) {
            onNodeWithContentDescription("fingerprint starts 7 C 4 1", substring = true)
                .performScrollTo()
                .assertIsDisplayed()
            onNodeWithContentDescription("A 7 F 3, 0 9 C 2", substring = true).performScrollTo().assertIsDisplayed()
            onNodeWithText("Cancel").assertIsDisplayed()
        }

    @Test
    fun cancelAndTheArrowGoOneStepBack() {
        val outputs = mutableListOf<Output>()
        show(Step.Waiting(null), outputs = outputs) {
            onNodeWithText("Checking the code\u2026").assertExists()
            onNodeWithText("Cancel").performClick()
            onNodeWithContentDescription("Back to new message").performClick()
        }
        assertEquals(listOf<Output>(Output.Back, Output.Back), outputs)
    }

    @Test
    fun eachResultHasATitleAndOnlyTheOneThatWentWellHasNoTryAgain() {
        val titles =
            mapOf(
                ScanResult.Verified to "verified each other",
                ScanResult.TheySawDifferentCode to "Not verified",
                ScanResult.NotACode to "This is not a bitMessages code",
                ScanResult.Yours to "This is your own code",
                ScanResult.NotNear to "The phones are not connected",
                ScanResult.TooOld to "The code was too old",
                ScanResult.NoAnswer to "No answer",
                ScanResult.NotStored to "Could not save",
                ScanResult.Blocked to "Not possible for a blocked contact",
            )
        assertEquals(ScanResult.entries.toSet(), titles.keys)
        for ((result, title) in titles) show(
            Step.Result(result),
            known = result == ScanResult.Verified || result == ScanResult.TheySawDifferentCode,
        ) {
            onNodeWithText(title, substring = true).assertExists()
            if (result == ScanResult.Verified) onNodeWithText("Try again").assertDoesNotExist()
            else onNodeWithText("Try again").performClick()
            if (result != ScanResult.Verified) onNodeWithText("Point the camera", substring = true).assertExists()
        }
    }
}
