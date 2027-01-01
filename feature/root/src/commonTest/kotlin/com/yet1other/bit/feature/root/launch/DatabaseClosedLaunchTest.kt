package com.yet1other.bit.feature.root.launch

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.lifecycle.stop
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.settings.model.Appearance
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.feature.call.main.CallComponent
import com.yet1other.bit.feature.root.launch.DatabaseClosedComponent.Why
import com.yet1other.bit.feature.root.launch.LaunchComponent.Child
import com.yet1other.bit.feature.root.launch.LaunchComponent.Start
import com.yet1other.bit.feature.root.link.AppLink
import com.yet1other.bit.feature.root.main.RootComponent
import com.yet1other.bit.feature.wipe.PreviewWipeComponent
import com.yet1other.bit.feature.wipe.WipeComponent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

/** A launch over a database that cannot be opened (ADR-006 §6): one screen, no graph, and the ways out of it. */
@OptIn(ExperimentalCoroutinesApi::class)
class DatabaseClosedLaunchTest {

    private val main = StandardTestDispatcher()
    private val lifecycle = LifecycleRegistry()
    private var tries = 0
    private var wipeOutput: (WipeComponent.Output) -> Unit = {}
    private val wipes = WipeComponent.Factory { _, onOutput ->
        wipeOutput = onOutput
        PreviewWipeComponent()
    }
    private var answer: suspend () -> Start = { error("no answer") }

    @BeforeTest fun setUp() = Dispatchers.setMain(main)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun closed(why: Why): Start.DatabaseClosed =
        Start.DatabaseClosed(why, wipes) {
            tries++
            answer()
        }

    private fun ready() = Start.Ready({ context, _ -> Root(context) }, MutableStateFlow(WipeState.Idle))

    private fun launch(start: Start, link: AppLink? = null) =
        launchComponent(DefaultComponentContext(lifecycle), start, link)

    private fun ready(restoresState: Boolean, links: MutableList<AppLink?>) =
        Start.Ready(
            { context, link -> Root(context).also { links += link } },
            MutableStateFlow(WipeState.Idle),
            restoresState,
        )

    private val LaunchComponent.shown
        get() = stack.value.active.instance

    private val LaunchComponent.closed
        get() = assertIs<Child.DatabaseClosed>(shown).component

    private fun test(block: suspend TestScope.() -> Unit) = runTest(main) { block() }

    @Test
    fun whatTheUserSeesAndMayDo() = test {
        for (why in Why.entries) {
            val launch = launch(closed(why))
            assertEquals(why, launch.closed.model.value.why)
            assertEquals(why != Why.NotNow && why != Why.NotReady, launch.closed.model.value.canErase)
            assertEquals(1, launch.stack.value.items.size)
        }
    }

    @Test
    fun aTryThatOpensPutsTheAppInItsPlace() = test {
        val launch = launch(closed(Why.Unreadable))
        lifecycle.resume()
        answer = { ready() }

        launch.closed.onTryAgainClicked()
        assertTrue(launch.closed.model.value.trying)
        testScheduler.runCurrent()

        assertIs<Child.Main>(launch.shown)
        assertEquals(1, launch.stack.value.items.size)
        assertEquals(1, tries)
    }

    @Test
    fun aDoubleTapTriesOnce() = test {
        val launch = launch(closed(Why.Unreadable))
        lifecycle.resume()
        val gate = CompletableDeferred<Start>()
        answer = { gate.await() }

        launch.closed.onTryAgainClicked()
        launch.closed.onTryAgainClicked()
        testScheduler.runCurrent()
        launch.closed.onTryAgainClicked()
        gate.complete(ready())
        testScheduler.runCurrent()

        assertEquals(1, tries)
        assertIs<Child.Main>(launch.shown)
    }

    @Test
    fun aTryThatDoesNotHelpIsSeenForAMomentAndCanBeDoneAgain() = test {
        val launch = launch(closed(Why.Unreadable))
        lifecycle.resume()
        answer = { closed(Why.Unreadable) }
        val component = launch.closed

        component.onTryAgainClicked()
        testScheduler.runCurrent()
        assertTrue(component.model.value.trying)
        component.onEraseClicked()
        assertIs<Child.DatabaseClosed>(launch.shown, "not while a try runs")
        advanceTimeBy(DefaultDatabaseClosedComponent.SHOWN_MILLIS + 1)

        assertSame(component, launch.closed, "the same screen")
        assertFalse(component.model.value.trying)
        component.onTryAgainClicked()
        testScheduler.runCurrent()
        assertEquals(2, tries)
    }

    /** After the first unlock the same phone may say something else. */
    @Test
    fun aTryCanFindAnotherReason() = test {
        val launch = launch(closed(Why.NotNow))
        answer = { closed(Why.Unreadable) }
        lifecycle.resume()
        testScheduler.runCurrent()

        assertEquals(Why.Unreadable, launch.closed.model.value.why)
        assertEquals(1, launch.stack.value.items.size)
        answer = { Start.DatabaseNewer(wipes) }
        launch.closed.onTryAgainClicked()
        testScheduler.runCurrent()
        assertEquals(Child.DatabaseNewer, launch.shown)
    }

    @Test
    fun whatIsNotGivenNowIsAskedForAgainEachTimeTheAppComesToTheFront() = test {
        val launch = launch(closed(Why.NotNow))
        answer = { closed(Why.NotNow) }
        lifecycle.resume()
        testScheduler.runCurrent()
        assertEquals(1, tries)
        assertFalse(launch.closed.model.value.trying, "nobody asked for it")

        lifecycle.stop()
        testScheduler.runCurrent()
        assertEquals(1, tries)
        answer = { ready() }
        lifecycle.resume()
        testScheduler.runCurrent()

        assertEquals(2, tries)
        assertIs<Child.Main>(launch.shown)
    }

    @Test
    fun whatNobodyCanReadIsNotAskedForByItself() = test {
        launch(closed(Why.Unreadable))
        launch(closed(Why.OlderVersion))
        launch(closed(Why.DamagedKey))
        launch(closed(Why.Damaged))
        lifecycle.resume()
        testScheduler.runCurrent()

        assertEquals(0, tries)
    }

    @Test
    fun eraseOpensTheWipeWithItsHoldAndCloseGoesBack() = test {
        val launch = launch(closed(Why.Unreadable))
        lifecycle.resume()
        val component = launch.closed

        component.onEraseClicked()
        launch.openWipe()
        assertIs<Child.Erase>(launch.shown)
        assertEquals(2, launch.stack.value.items.size, "the shortcut opens no second one")

        wipeOutput(WipeComponent.Output.Close)
        assertSame(component, launch.closed)

        // Apple goes on in the same process after the wipe.
        launch.openWipe()
        launch.show(ready())
        assertIs<Child.Main>(launch.shown)
        assertEquals(1, launch.stack.value.items.size)
    }

    @Test
    fun theScreenOffersNoEraseOfWhatIsFineButTheShortcutOpensIt() = test {
        for (why in listOf(Why.NotNow, Why.NotReady)) {
            val launch = launch(closed(why))
            answer = { closed(why) }
            lifecycle.resume()

            launch.closed.onEraseClicked()
            assertIs<Child.DatabaseClosed>(launch.shown)

            launch.openWipe()
            assertIs<Child.Erase>(launch.shown)
            wipeOutput(WipeComponent.Output.Close)
            assertIs<Child.DatabaseClosed>(launch.shown)
        }
    }

    /** A try that ran goes through while somebody is about to erase. */
    @Test
    fun theWipeStaysInFrontWhenTheDatabaseOpensUnderIt() = test {
        val launch = launch(closed(Why.NotNow))
        launch.openWipe()
        val erase = launch.shown

        launch.show(closed(Why.Unreadable))
        assertSame(erase, launch.shown)
        assertEquals(2, launch.stack.value.items.size)

        launch.show(ready())
        assertEquals(1, assertIs<Root>(assertIs<Child.Main>(launch.shown).root).wipesOpened)
    }

    /**
     * Somebody is about to erase when the damage is found: C11 stays in front, and Close leads to the screen that says
     * why the app is gone.
     */
    @Test
    fun theWipeOfTheAppStaysInFrontWhenItsDatabaseIsFoundDamaged() = test {
        val launch = launch(ready())
        assertIs<Root>(assertIs<Child.Main>(launch.shown).root).wipe.value =
            ChildSlot(com.arkivanov.decompose.Child.Created(Unit, PreviewWipeComponent()))

        launch.show(closed(Why.Damaged))
        assertIs<Child.Erase>(launch.shown)

        wipeOutput(WipeComponent.Output.Close)
        assertEquals(Why.Damaged, launch.closed.model.value.why)
    }

    /**
     * Apple goes on after a wipe, and the phone may not give the new app its database. The C11 that did the wipe is
     * done: a new one over the closed screen would ask for a hold again.
     */
    @Test
    fun aWipeOfTheAppLeavesNoC11OverAClosedDatabase() = test {
        val launch = launch(ready())
        assertIs<Root>(assertIs<Child.Main>(launch.shown).root).wipe.value =
            ChildSlot(com.arkivanov.decompose.Child.Created(Unit, Erased()))

        launch.show(closed(Why.NotReady))

        assertEquals(Why.NotReady, launch.closed.model.value.why)
        assertEquals(1, launch.stack.value.items.size)
    }

    /** Also when the screen under C11 said the same before. */
    @Test
    fun aWipeFromAClosedDatabaseLeavesNoC11OverTheNextOne() = test {
        for (next in listOf(Why.NotReady, Why.NotNow)) {
            val done = Erased()
            val launch = launch(Start.DatabaseClosed(Why.NotReady, { _, _ -> done }) { error("no try") })
            launch.openWipe()
            assertIs<Child.Erase>(launch.shown)

            launch.show(closed(next))

            assertEquals(next, launch.closed.model.value.why)
            assertEquals(1, launch.stack.value.items.size)
        }
    }

    /** The whole file is read first, which takes a while; the same answer again is the same screen. */
    @Test
    fun aDamagedDatabaseIsTriedAgainAndOpensWhenItIsWhole() = test {
        val launch = launch(ready())
        val damaged = closed(Why.Damaged)
        launch.show(damaged)
        lifecycle.resume()
        testScheduler.runCurrent()
        assertEquals(0, tries, "only the user asks")
        val screen = launch.closed
        assertTrue(screen.model.value.canErase)

        answer = {
            delay(20_000)
            damaged
        }
        screen.onTryAgainClicked()
        assertTrue(screen.model.value.trying, "seen at once")
        advanceTimeBy(19_000)
        screen.onTryAgainClicked()
        assertEquals(1, tries, "one at a time")
        assertTrue(screen.model.value.trying)
        advanceTimeBy(2_000)
        assertSame(screen, launch.closed)
        assertFalse(screen.model.value.trying)

        val links = mutableListOf<AppLink?>()
        launch.openLink(AppLink.Chat(ChatId(1)))
        answer = { ready(restoresState = true, links) }
        screen.onTryAgainClicked()
        testScheduler.runCurrent()
        assertIs<Child.Main>(launch.shown)
        assertEquals(listOf<AppLink?>(AppLink.Chat(ChatId(1))), links, "asked for while the screen was there")
    }

    /** On Android the end of the check restarts the app, and C11 would be gone under the finger. */
    @Test
    fun anOpenC11EndsTheCheckAndStaysUntilItIsClosed() = test {
        for (open in listOf<(LaunchComponent) -> Unit>({ it.closed.onEraseClicked() }, { it.openWipe() })) {
            val launch = launch(closed(Why.Damaged))
            var ended = false
            var opened = false
            answer = {
                try {
                    delay(20_000)
                    opened = true
                    ready()
                } finally {
                    ended = true
                }
            }
            val screen = launch.closed
            screen.onTryAgainClicked()
            advanceTimeBy(10_000)

            open(launch)
            assertIs<Child.Erase>(launch.shown)
            advanceTimeBy(60_000)
            assertTrue(ended)
            assertFalse(opened)
            assertIs<Child.Erase>(launch.shown, "until the person closes it")

            wipeOutput(WipeComponent.Output.Close)
            assertSame(screen, launch.closed)
            assertFalse(screen.model.value.trying)
            screen.onTryAgainClicked()
            advanceTimeBy(21_000)
            assertIs<Child.Main>(launch.shown, "it can be tried again")
        }
    }

    @Test
    fun afterAWipeTheNewAppOpensNoSecondOne() = test {
        val launch = launch(closed(Why.NotNow))
        launch.openWipe()

        launch.show(
            Start.Ready({ context, _ -> Root(context) }, MutableStateFlow(WipeState.Idle), restoresState = false),
        )

        assertEquals(0, assertIs<Root>(assertIs<Child.Main>(launch.shown).root).wipesOpened)
    }

    /**
     * A tap on a notification while the database is closed: the chat opens with the app, the last one that was asked
     * for.
     */
    @Test
    fun theNewestLinkWaitsForTheFirstApp() = test {
        val links = mutableListOf<AppLink?>()
        val launch = launch(closed(Why.NotNow), AppLink.Chat(ChatId(1)))
        launch.show(closed(Why.DamagedKey))
        launch.show(ready(restoresState = true, links))
        launch.show(ready(restoresState = true, links))
        assertEquals(listOf<AppLink?>(AppLink.Chat(ChatId(1)), null), links, "for the first one only")

        links.clear()
        val other = launch(closed(Why.NotNow), AppLink.Chat(ChatId(1)))
        other.openLink(AppLink.Chat(ChatId(2)))
        other.show(ready(restoresState = true, links))
        assertEquals(listOf<AppLink?>(AppLink.Chat(ChatId(2))), links)
    }

    @Test
    fun aLinkFromBeforeAWipeIsGone() = test {
        val links = mutableListOf<AppLink?>()
        val launch = launch(closed(Why.Unreadable), AppLink.Chat(ChatId(1)))
        launch.show(ready(restoresState = false, links))
        assertEquals(listOf<AppLink?>(null), links)
    }

    /** The user's try and one that the system caused end with the same app. */
    @Test
    fun theSameAppShownTwiceKeepsItsRoot() = test {
        val launch = launch(closed(Why.NotNow))
        val app = ready()

        launch.show(app)
        val root = assertIs<Child.Main>(launch.shown).root
        launch.show(app)

        assertSame(root, assertIs<Child.Main>(launch.shown).root)
    }

    /** C11 once the erase has run: it shows that to the end. */
    private class Erased : WipeComponent by PreviewWipeComponent() {
        override val model: Value<WipeComponent.Model> =
            MutableValue(WipeComponent.Model(WipeComponent.State.Erasing, holdMillis = 3_000))
    }

    private class Root(context: ComponentContext) : RootComponent, ComponentContext by context {
        var wipesOpened = 0
        override val stack: Value<ChildStack<*, RootComponent.Child>> =
            MutableValue(ChildStack(configuration = Unit, instance = RootComponent.Child.Waiting(blocked = false)))
        override val theme: Value<ThemeMode> = MutableValue(ThemeMode.System)
        override val appearance: Value<Appearance> = MutableValue(Appearance())
        val wipe = MutableValue(ChildSlot<Unit, WipeComponent>())
        override val wipeSlot: Value<ChildSlot<*, WipeComponent>> = wipe
        override val callSlot: Value<ChildSlot<*, CallComponent>> = MutableValue(ChildSlot<Unit, CallComponent>())

        override fun onBackClicked() = Unit

        override fun openWipe() {
            wipesOpened++
        }

        override fun openLink(link: AppLink) = Unit
    }
}
