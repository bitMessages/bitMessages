package com.yet1other.bit.feature.root.launch

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.domain.settings.Appearance
import com.yet1other.bit.domain.settings.ThemeMode
import com.yet1other.bit.feature.root.RootComponent
import com.yet1other.bit.feature.root.launch.LaunchComponent.Child
import com.yet1other.bit.feature.root.launch.LaunchComponent.Start
import com.yet1other.bit.feature.wipe.PreviewWipeComponent
import com.yet1other.bit.feature.wipe.WipeComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LaunchComponentTest {

    private val lifecycle = LifecycleRegistry().apply { resume() }
    private val roots = mutableListOf<FakeRoot>()
    private var wipesMade = 0

    private val rootFactory = RootComponent.Factory { context -> FakeRoot(context).also { roots += it } }
    private val wipeFactory = WipeComponent.Factory { _, _ -> wipesMade++; PreviewWipeComponent() }

    private fun launch(start: Start) = launchComponent(DefaultComponentContext(lifecycle), start)

    @Test
    fun aReadyLaunchShowsTheAppAndTheShortcutOpensC11OverIt() {
        val launch = launch(Start.Ready(rootFactory))

        val main = assertIs<Child.Main>(launch.stack.value.active.instance)
        assertSame(roots.single(), main.root)
        launch.openWipe()
        assertEquals(1, roots.single().wipesOpened)
    }

    @Test
    fun aWipeThatFailedAgainAtLaunchShowsOnlyC11AndMakesNoRoot() {
        val launch = launch(Start.WipeUnfinished(wipeFactory))

        assertIs<Child.WipeUnfinished>(launch.stack.value.active.instance)
        assertEquals(1, launch.stack.value.items.size)
        assertEquals(1, wipesMade)
        launch.openWipe()
        assertTrue(roots.isEmpty(), "no root, so nothing reaches the graph")
    }

    @Test
    fun aNewerDatabaseShowsOnlyItsScreen() {
        val launch = launch(Start.DatabaseNewer)

        assertEquals(Child.DatabaseNewer, launch.stack.value.active.instance)
        assertTrue(roots.isEmpty())
        assertEquals(0, wipesMade)
    }

    @Test
    fun aFinishedRetryShowsANewRootInPlaceOfC11() {
        val launch = launch(Start.WipeUnfinished(wipeFactory))

        launch.showApp(rootFactory)

        assertSame(roots.single(), assertIs<Child.Main>(launch.stack.value.active.instance).root)
        assertEquals(1, launch.stack.value.items.size, "no way back to C11")
    }

    @Test
    fun aWipeOnApplePlatformsDestroysTheOldRootAndShowsANewOne() {
        val launch = launch(Start.Ready(rootFactory))
        val old = roots.single()

        launch.showApp(rootFactory)

        val new = assertIs<Child.Main>(launch.stack.value.active.instance).root
        assertNotSame<RootComponent>(old, new)
        assertEquals(Lifecycle.State.DESTROYED, old.lifecycle.state)
        assertEquals(1, launch.stack.value.items.size)
    }

    private class FakeRoot(context: ComponentContext) : RootComponent, ComponentContext by context {
        var wipesOpened = 0
        override val stack: Value<ChildStack<*, RootComponent.Child>> =
            MutableValue(ChildStack(configuration = Unit, instance = RootComponent.Child.Waiting(blocked = false)))
        override val theme: Value<ThemeMode> = MutableValue(ThemeMode.System)
        override val appearance: Value<Appearance> = MutableValue(Appearance())
        override val wipeSlot: Value<ChildSlot<*, WipeComponent>> = MutableValue(ChildSlot<Unit, WipeComponent>())
        override fun onBackClicked() = Unit
        override fun openWipe() {
            wipesOpened++
        }
    }
}
