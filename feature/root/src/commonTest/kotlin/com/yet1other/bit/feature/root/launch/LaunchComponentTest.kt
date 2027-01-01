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
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.settings.model.Appearance
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.domain.wipe.WipeStep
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
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@OptIn(ExperimentalCoroutinesApi::class)
class LaunchComponentTest {

    private val lifecycle = LifecycleRegistry().apply { resume() }
    private val roots = mutableListOf<FakeRoot>()
    private var wipesMade = 0

    private val rootFactory = RootComponent.Factory { context, startLink ->
        FakeRoot(context, startLink).also { roots += it }
    }
    private var wipeOutput: (WipeComponent.Output) -> Unit = {}
    private val wipeFactory = WipeComponent.Factory { _, onOutput ->
        wipesMade++
        wipeOutput = onOutput
        PreviewWipeComponent()
    }

    /** The screen of a closed database has a scope of its own. */
    @BeforeTest fun setMain() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest fun resetMain() = Dispatchers.resetMain()

    private val newer = Start.DatabaseNewer(wipeFactory)

    private val wipeState = MutableStateFlow<WipeState>(WipeState.Idle)

    private fun ready(restoresState: Boolean = true) = Start.Ready(rootFactory, wipeState, restoresState)

    private fun launch(start: Start, startLink: AppLink? = null) =
        launchComponent(DefaultComponentContext(lifecycle), start, startLink)

    @Test
    fun aReadyLaunchShowsTheAppAndTheShortcutOpensC11OverIt() {
        val launch = launch(ready())

        val main = assertIs<Child.Main>(launch.stack.value.active.instance)
        assertSame(roots.single(), main.root)
        launch.openWipe()
        assertEquals(1, roots.single().wipesOpened)
    }

    @Test
    fun aLinkReachesTheAppsRootAndNoOtherScreen() {
        val link = AppLink.Chat(ChatId(1))

        launch(newer).openLink(link)
        val launch = launch(Start.WipeUnfinished(wipeFactory))
        launch.openLink(link)
        assertTrue(roots.isEmpty())

        launch.show(ready())
        assertEquals(emptyList(), roots.single().links, "a link asked for before the wipe finished is gone")
        launch.openLink(link)
        assertEquals(listOf<AppLink>(link), roots.single().links)
    }

    @Test
    fun aStartLinkGoesToTheFirstRootThroughItsFactoryAndToNoLaterOne() {
        val link = AppLink.Chat(ChatId(1))
        val launch = launch(ready(), link)

        assertEquals(link, roots.single().startLink)
        assertEquals(emptyList(), roots.single().links)

        launch.show(ready())
        assertNull(roots.last().startLink, "the new root after a wipe starts without it")
        assertEquals(emptyList(), roots.last().links)
    }

    @Test
    fun aStartLinkIsGoneOnALaunchWithoutAGraph() {
        val launch = launch(Start.WipeUnfinished(wipeFactory), AppLink.Chat(ChatId(1)))
        launch.show(ready())

        assertNull(roots.single().startLink)
        assertEquals(emptyList(), roots.single().links)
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

    /** The launch showed it while it still ran the wipe. */
    @Test
    fun aResumedWipeThatFailsLateKeepsItsScreen() {
        val launch = launch(Start.WipeUnfinished(wipeFactory))
        val before = launch.stack.value.active.instance

        launch.show(Start.WipeUnfinished(wipeFactory))

        assertSame(before, launch.stack.value.active.instance)
        assertEquals(1, wipesMade)
    }

    @Test
    fun aNewerDatabaseShowsOnlyItsScreen() {
        val launch = launch(newer)

        assertEquals(Child.DatabaseNewer, launch.stack.value.active.instance)
        assertTrue(roots.isEmpty())
        assertEquals(0, wipesMade)
    }

    /** The screen has no button for it, the app shortcut and the quick action do. */
    @Test
    fun theShortcutOpensC11OverTheScreenOfANewerDatabase() {
        val launch = launch(newer)

        launch.openWipe()
        launch.openWipe()

        assertIs<Child.Erase>(launch.stack.value.active.instance)
        assertEquals(2, launch.stack.value.items.size)
        assertEquals(1, wipesMade)
        assertTrue(roots.isEmpty())

        wipeOutput(WipeComponent.Output.Close)
        assertEquals(Child.DatabaseNewer, launch.stack.value.active.instance)

        // Apple goes on in the same process after the wipe.
        launch.openWipe()
        launch.show(ready(restoresState = false))
        assertIs<Child.Main>(launch.stack.value.active.instance)
        assertEquals(1, launch.stack.value.items.size)
        assertEquals(0, roots.single().wipesOpened)
    }

    /**
     * Found while the app ran: the root goes with its state, and a process that dies meanwhile starts as if it had
     * never been saved.
     */
    @Test
    fun aDamagedDatabaseTakesThePlaceOfTheAppAndNothingOfItIsSaved() {
        val damaged = Start.DatabaseClosed(Why.Damaged, wipeFactory) { error("no try") }
        val saved =
            process(savedApp("old"), ready()) { launch ->
                launch.show(damaged)

                assertEquals(Lifecycle.State.DESTROYED, roots.last().lifecycle.state)
                assertEquals(
                    Why.Damaged,
                    assertIs<Child.DatabaseClosed>(launch.stack.value.active.instance).component.model.value.why,
                )
                assertEquals(1, launch.stack.value.items.size, "no way back to the app")
            }
        assertNothingSavedIn(saved, "a damaged database")
    }

    @Test
    fun aFinishedRetryShowsANewRootInPlaceOfC11() {
        val launch = launch(Start.WipeUnfinished(wipeFactory))

        launch.show(ready())

        assertSame(roots.single(), assertIs<Child.Main>(launch.stack.value.active.instance).root)
        assertEquals(1, launch.stack.value.items.size, "no way back to C11")
    }

    @Test
    fun aWipeOnApplePlatformsDestroysTheOldRootAndShowsANewOne() {
        val launch = launch(ready())
        val old = roots.single()

        launch.show(ready())

        val new = assertIs<Child.Main>(launch.stack.value.active.instance).root
        assertNotSame<RootComponent>(old, new)
        assertEquals(Lifecycle.State.DESTROYED, old.lifecycle.state)
        assertEquals(1, launch.stack.value.items.size)
    }

    /** One process: restored with [saved], runs [block], then the system saves. Through JSON, as on iOS. */
    private fun process(
        saved: String?,
        start: Start,
        startLink: AppLink? = null,
        block: (LaunchComponent) -> Unit = {},
    ): String {
        val keeper = StateKeeperDispatcher(saved?.let { Json.decodeFromString(SerializableContainer.serializer(), it) })
        block(
            launchComponent(DefaultComponentContext(LifecycleRegistry().apply { resume() }, keeper), start, startLink),
        )
        return Json.encodeToString(SerializableContainer.serializer(), keeper.save())
    }

    /**
     * [saved] holds nothing of a tree: the next launch's root starts with no screens. Compared by what a new process
     * restores, not as text: on the JVM the saved state is zipped with the time of the save (2 s steps).
     */
    private fun assertNothingSavedIn(saved: String, message: String? = null) {
        wipeState.value = WipeState.Idle
        process(saved, ready())
        assertNull(roots.last().screens, message)
    }

    private fun savedApp(screens: String): String = process(null, ready()) { roots.last().screens = screens }

    @Test
    fun aNormalLaunchRestoresTheAppAgainAndAgain() {
        val first = savedApp("chat with Ann")
        val second = process(first, ready())
        assertEquals("chat with Ann", roots.last().screens)
        process(second, ready())
        assertEquals("chat with Ann", roots.last().screens)
    }

    /** Its saved screens would hide a start link, so the restored root is asked as in a running app. */
    @Test
    fun aStartLinkOverARestoredAppIsOpenedInIt() {
        val link = AppLink.Chat(ChatId(1))

        process(savedApp("chat with Ann"), ready(), startLink = link)

        assertEquals("chat with Ann", roots.last().screens)
        assertNull(roots.last().startLink)
        assertEquals(listOf<AppLink>(link), roots.last().links)
    }

    @Test
    fun aStartLinkOverAStateThatIsDroppedGoesThroughTheFactory() {
        val link = AppLink.Chat(ChatId(1))

        process(savedApp("old"), ready(restoresState = false), startLink = link)

        assertEquals(link, roots.last().startLink)
        assertEquals(emptyList(), roots.last().links)
    }

    @Test
    fun aWipeFinishedFromTheFailedScreenLeavesNothingOfTheOldState() {
        val old = savedApp("old")
        val after = process(old, Start.WipeUnfinished(wipeFactory)) { it.show(ready()) }
        assertNull(roots.last().screens, "the new root starts with no saved state")

        process(after, ready())

        assertNull(roots.last().screens, "nor does the next launch bring the old screens back")
    }

    @Test
    fun afterAWipeFromTheFailedScreenTheNewAppIsSavedAndRestored() {
        val after =
            process(savedApp("old"), Start.WipeUnfinished(wipeFactory)) {
                it.show(ready())
                roots.last().screens = "new"
            }

        process(after, ready())

        assertEquals("new", roots.last().screens)
    }

    @Test
    fun aLaterFailedResumeRestoresNoConfigurationThatNeedsAGraph() {
        val after = process(savedApp("old"), Start.WipeUnfinished(wipeFactory)) { it.show(ready()) }
        val next = process(after, ready())

        for (saved in listOf(after, next)) {
            process(saved, Start.WipeUnfinished(wipeFactory)) {
                assertIs<Child.WipeUnfinished>(it.stack.value.active.instance)
            }
            process(saved, newer) { assertEquals(Child.DatabaseNewer, it.stack.value.active.instance) }
        }
    }

    @Test
    fun aLaunchWithoutAGraphDropsTheOldStateAndSavesNone() {
        val old = savedApp("old")

        assertNothingSavedIn(process(old, Start.WipeUnfinished(wipeFactory)), "no graph")
        assertNothingSavedIn(process(old, newer), "a newer database")
    }

    @Test
    fun aLaunchThatFinishedTheWipeDropsTheOldStateAndSavesItsOwn() {
        val after =
            process(savedApp("old"), ready(restoresState = false)) {
                assertNull(roots.last().screens)
                roots.last().screens = "new"
            }

        process(after, ready())

        assertEquals("new", roots.last().screens)
    }

    @Test
    fun aWipeOfARunningAppSavesOnlyTheNewRoot() {
        val after =
            process(savedApp("old"), ready()) {
                it.show(ready())
                assertNull(roots.last().screens)
                roots.last().screens = "new"
            }

        process(after, ready())

        assertEquals("new", roots.last().screens)
    }

    @Test
    fun nothingIsSavedWhileAWipeRunsOrAfterItFailed() {
        val old = savedApp("old")

        for (state in listOf(WipeState.Erasing(WipeStep.Keys), WipeState.Failed(WipeStep.Files), WipeState.Done)) {
            wipeState.value = WipeState.Idle
            assertNothingSavedIn(process(old, ready()) { wipeState.value = state }, "$state")
        }
    }

    /** The count of the screens starts again in a new process, and the restored one still has its number. */
    @Test
    fun aWipeAfterARestoreStillMakesANewRoot() {
        val saved = process(null, ready()) { it.show(ready(restoresState = false)) }

        process(saved, ready()) { launch ->
            val restored = roots.last()

            launch.show(ready(restoresState = false))

            assertNotSame<Any>(restored, assertIs<Child.Main>(launch.stack.value.active.instance).root)
            assertEquals(Lifecycle.State.DESTROYED, restored.lifecycle.state)
            assertEquals(1, launch.stack.value.items.size)
        }
    }

    private class FakeRoot(context: ComponentContext, val startLink: AppLink?) :
        RootComponent, ComponentContext by context {
        var wipesOpened = 0
        val links = mutableListOf<AppLink>()

        /** Stands for the navigation below the root: restored, and saved with it. */
        var screens: String? = stateKeeper.consume("screens", String.serializer())

        init {
            stateKeeper.register("screens", String.serializer()) { screens }
        }

        override val stack: Value<ChildStack<*, RootComponent.Child>> =
            MutableValue(ChildStack(configuration = Unit, instance = RootComponent.Child.Waiting(blocked = false)))
        override val theme: Value<ThemeMode> = MutableValue(ThemeMode.System)
        override val appearance: Value<Appearance> = MutableValue(Appearance())
        override val wipeSlot: Value<ChildSlot<*, WipeComponent>> = MutableValue(ChildSlot<Unit, WipeComponent>())
        override val callSlot: Value<ChildSlot<*, CallComponent>> = MutableValue(ChildSlot<Unit, CallComponent>())

        override fun onBackClicked() = Unit

        override fun openWipe() {
            wipesOpened++
        }

        override fun openLink(link: AppLink) {
            links += link
        }
    }
}
