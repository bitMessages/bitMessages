package com.yet1other.bit.ui.screens.root.main

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackHandler
import com.yet1other.bit.domain.settings.model.Appearance
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.feature.avatar.PreviewAvatarPickerComponent
import com.yet1other.bit.feature.call.main.CallComponent
import com.yet1other.bit.feature.onboarding.OnboardingComponent
import com.yet1other.bit.feature.onboarding.PreviewOnboardingComponent
import com.yet1other.bit.feature.root.link.AppLink
import com.yet1other.bit.feature.root.main.RootComponent
import com.yet1other.bit.feature.wipe.PreviewWipeComponent
import com.yet1other.bit.feature.wipe.WipeComponent
import com.yet1other.bit.resources.AppTheme
import kotlin.test.Test
import kotlin.test.assertIs

/** A sheet is a window over the app's own: C11 opened by a shortcut must not lie behind it. */
@OptIn(ExperimentalTestApi::class)
class WipeOverSheetTest {

    @Test
    fun theHoldButtonCanBePressedAndTheSheetIsBackAfterClose() = runComposeUiTest {
        val root = Root()
        setContent { AppTheme(darkTheme = false) { RootContent(root) } }
        onNodeWithText(IN_SHEET).assertIsDisplayed()

        val wipe = PreviewWipeComponent()
        root.wipeSlot.value = ChildSlot(Child.Created("wipe", wipe))
        onNodeWithText(IN_SHEET).assertDoesNotExist()
        holdButton().assertIsDisplayed()
        // One window is left, and a finger where the button stands reaches it.
        val button = holdButton().fetchSemanticsNode().boundsInRoot.center
        onRoot().performTouchInput { down(button) }
        assertIs<WipeComponent.State.Holding>(wipe.model.value.state)
        onRoot().performTouchInput { up() }

        root.wipeSlot.value = ChildSlot<Any, WipeComponent>()
        onNodeWithText(IN_SHEET).assertIsDisplayed()
    }

    private fun ComposeUiTest.holdButton() =
        onNode(hasContentDescription("Erase", substring = true) and !hasContentDescription("Close without erasing"))

    private class Onboarding(preview: PreviewOnboardingComponent = PreviewOnboardingComponent()) :
        OnboardingComponent by preview {
        override val sheetSlot =
            MutableValue<ChildSlot<*, OnboardingComponent.Sheet>>(
                ChildSlot(
                    Child.Created("avatar", OnboardingComponent.Sheet.AvatarPicker(PreviewAvatarPickerComponent())),
                ),
            )
    }

    private class Root : RootComponent {
        override val backHandler: BackHandler = BackDispatcher()
        override val stack =
            MutableValue<ChildStack<*, RootComponent.Child>>(
                ChildStack<Any, RootComponent.Child>(
                    Child.Created("onboarding", RootComponent.Child.Onboarding(Onboarding())),
                ),
            )
        override val theme = MutableValue(ThemeMode.Light)
        override val appearance = MutableValue(Appearance())
        override val wipeSlot = MutableValue<ChildSlot<*, WipeComponent>>(ChildSlot<Any, WipeComponent>())
        override val callSlot: Value<ChildSlot<*, CallComponent>> = MutableValue(ChildSlot<Unit, CallComponent>())

        override fun onBackClicked() = Unit

        override fun openWipe() = Unit

        override fun openLink(link: AppLink) = Unit
    }

    private companion object {
        const val IN_SHEET = "Choose an avatar"
    }
}
