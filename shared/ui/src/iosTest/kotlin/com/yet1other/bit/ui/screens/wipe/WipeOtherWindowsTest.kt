package com.yet1other.bit.ui.screens.wipe

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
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
import com.yet1other.bit.feature.call.main.CallComponent
import com.yet1other.bit.feature.root.launch.LaunchComponent
import com.yet1other.bit.feature.root.link.AppLink
import com.yet1other.bit.feature.root.main.RootComponent
import com.yet1other.bit.feature.wipe.PreviewWipeComponent
import com.yet1other.bit.feature.wipe.WipeComponent
import com.yet1other.bit.ui.common.LocalOtherWindows
import com.yet1other.bit.ui.common.OtherWindows
import com.yet1other.bit.ui.screens.root.launch.LaunchContent
import kotlin.test.Test
import kotlin.test.assertEquals

/** Other apps' windows are hidden while C11 is on the screen and at no other time. */
@OptIn(ExperimentalTestApi::class)
class WipeOtherWindowsTest {

    private val calls = mutableListOf<String>()
    private var windows by mutableStateOf(OtherWindows { calls += "first $it" })
    private val launch = Launch()

    @Test
    fun onlyWhileC11LiesOverTheApp() = runLaunch {
        assertEquals(emptyList(), calls)

        launch.root.wipeSlot.value = ChildSlot(Child.Created("wipe", PreviewWipeComponent()))
        waitForIdle()
        assertEquals(listOf("first true"), calls)

        launch.root.wipeSlot.value = ChildSlot<Any, WipeComponent>()
        waitForIdle()
        assertEquals(listOf("first true", "first false"), calls)
    }

    @Test
    fun aNewRootAfterTheWipeAllowsThemAgain() = runLaunch {
        launch.root.wipeSlot.value = ChildSlot(Child.Created("wipe", PreviewWipeComponent()))
        waitForIdle()
        launch.show("new", LaunchComponent.Child.Main(Root()))
        waitForIdle()
        assertEquals(listOf("first true", "first false"), calls)
    }

    @Test
    fun whileC11IsAloneAfterAFailedResume() {
        launch.show(
            "wipe",
            LaunchComponent.Child.WipeUnfinished(PreviewWipeComponent(PreviewWipeComponent.State.Error)),
        )
        runLaunch {
            assertEquals(listOf("first true"), calls)
            launch.show("new", LaunchComponent.Child.Main(Root()))
            waitForIdle()
            assertEquals(listOf("first true", "first false"), calls)
        }
    }

    /** A recreated activity has another window. */
    @Test
    fun aNewWindowHidesThemTooAndTheOldOneStops() = runLaunch {
        launch.root.wipeSlot.value = ChildSlot(Child.Created("wipe", PreviewWipeComponent()))
        waitForIdle()
        windows = OtherWindows { calls += "second $it" }
        waitForIdle()
        assertEquals(listOf("first true", "first false", "second true"), calls)
    }

    private fun runLaunch(test: ComposeUiTest.() -> Unit) = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalOtherWindows provides windows) { LaunchContent(launch) }
        }
        waitForIdle()
        test()
    }

    private class Launch : LaunchComponent {
        val root = Root()
        override val backHandler: BackHandler = BackDispatcher()
        override val stack =
            MutableValue<ChildStack<*, LaunchComponent.Child>>(
                ChildStack<Any, LaunchComponent.Child>(Child.Created("main", LaunchComponent.Child.Main(root))),
            )

        fun show(key: String, child: LaunchComponent.Child) {
            stack.value = ChildStack<Any, LaunchComponent.Child>(Child.Created(key, child))
        }

        override fun openWipe() = Unit

        override fun openLink(link: AppLink) = Unit

        override fun show(start: LaunchComponent.Start) = Unit
    }

    private class Root : RootComponent {
        override val backHandler: BackHandler = BackDispatcher()
        override val stack =
            MutableValue<ChildStack<*, RootComponent.Child>>(
                ChildStack<Any, RootComponent.Child>(
                    Child.Created("waiting", RootComponent.Child.Waiting(blocked = true)),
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
}
