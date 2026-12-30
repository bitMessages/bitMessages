package com.yet1other.bit

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.feature.root.launch.LaunchComponent
import com.yet1other.bit.feature.root.link.AppLink
import com.yet1other.bit.feature.root.main.RootComponent
import com.yet1other.bit.feature.wipe.PreviewWipeComponent
import com.yet1other.bit.feature.wipe.WipeComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.serialization.builtins.serializer

/** What an Apple app is asked while its launch has no answer yet. */
@OptIn(ExperimentalCoroutinesApi::class)
class LaunchTreeTest {
    private val start = MutableStateFlow<AppStart>(AppStart.Opening())
    private val wipeState = MutableStateFlow<WipeState>(WipeState.Idle)
    private val roots = mutableListOf<Root>()
    private val chat = AppLink.Chat(ChatId(1))
    private val group = AppLink.Chat(ChatId(2))

    private class Root(val startLink: AppLink?, val restored: String?) {
        val links = mutableListOf<AppLink>()
        var wipesOpened = 0
    }

    private fun tree(scope: CoroutineScope = CoroutineScope(UnconfinedTestDispatcher())) =
        LaunchTree(start, scope) { stateKeeper ->
            DefaultComponentContext(LifecycleRegistry().apply { resume() }, stateKeeper = stateKeeper)
        }

    private val c11 = LaunchComponent.Start.WipeUnfinished(WipeComponent.Factory { _, _ -> PreviewWipeComponent() })

    private fun ready(restoresState: Boolean = true, screen: String = "chat") =
        AppStart.Ready(
            graph =
                proxy { name, _ ->
                    when (name) {
                        "getRootComponentFactory" ->
                            RootComponent.Factory { context, link ->
                                val root =
                                    Root(link, context.stateKeeper.consume(KEY, String.serializer())).also {
                                        roots += it
                                    }
                                context.stateKeeper.register(KEY, String.serializer()) { screen }
                                proxy { call, arguments ->
                                    when (call) {
                                        "openLink" -> Unit.also { root.links += arguments!!.single() as AppLink }
                                        "openWipe" -> Unit.also { root.wipesOpened++ }
                                        "getWipeSlot" -> MutableValue(ChildSlot<Any, Any>())
                                        else -> fail(call)
                                    }
                                }
                            }
                        "getWipeService" -> proxy<WipeService> { _, _ -> wipeState }
                        else -> fail(name)
                    }
                },
            restoresState = restoresState,
        )

    @Test
    fun nothingIsMadeUntilThereIsAnAnswerAndSomebodyWhoDraws() {
        val tree = tree()
        assertNull(tree.component())

        start.value = ready()
        assertTrue(roots.isEmpty(), "iOS woke the app for Bluetooth: no screens")

        val launch = assertNotNull(tree.component())
        assertSame(launch, tree.component())
        assertEquals(1, roots.size)
    }

    @Test
    fun theNewestLinkWaitsForTheAnswer() {
        val tree = tree()
        tree.openLink(chat)
        tree.openLink(group)
        start.value = ready()
        tree.component()

        assertEquals<AppLink?>(group, roots.single().startLink)
        tree.openLink(chat)
        assertEquals(listOf<AppLink>(chat), roots.single().links)
    }

    @Test
    fun theQuickActionWaitsForTheAnswer() {
        val tree = tree()
        tree.openWipe()
        assertNull(tree.component())
        start.value = ready()
        tree.component()

        assertEquals(1, roots.single().wipesOpened)
    }

    private fun savedByAnEarlierProcess(): SerializableContainer {
        start.value = ready(screen = "chat of Mia")
        val process = CoroutineScope(UnconfinedTestDispatcher() + Job())
        val state = tree(process).also { it.component() }.save()
        process.cancel()
        start.value = AppStart.Opening()
        roots.clear()
        return state
    }

    @Test
    fun stateThatIsSavedBeforeTheAnswerIsTheOneThatWasRestored() {
        val restored = savedByAnEarlierProcess()
        val killedInTheLaunch = tree().also { it.restore(restored) }.save()

        val tree = tree()
        tree.restore(killedInTheLaunch)
        start.value = ready()
        tree.component()

        assertEquals("chat of Mia", roots.single().restored)
    }

    @Test
    fun aWipeThatEndsAtLaunchTakesWhatWasRestoredWithIt() {
        val restored = savedByAnEarlierProcess()
        val tree = tree()
        tree.restore(restored)
        start.value = AppStart.Opening(c11)
        val launch = assertNotNull(tree.component())
        assertIs<LaunchComponent.Child.WipeUnfinished>(launch.stack.value.active.instance)

        start.value = ready(restoresState = false)

        assertIs<LaunchComponent.Child.Main>(launch.stack.value.active.instance)
        assertNull(roots.single().restored)
    }

    /** After a wipe in a process that goes on: C11 stays until the next app is there. */
    @Test
    fun aTreeStaysAsItIsWhileTheNextAppIsOpened() {
        start.value = ready()
        val tree = tree()
        val launch = assertNotNull(tree.component())
        val before = launch.stack.value.active.instance

        start.value = AppStart.Opening()
        assertSame(launch, tree.component())
        assertSame(before, launch.stack.value.active.instance)

        start.value = ready(restoresState = false)
        assertEquals(2, roots.size)
    }

    private inline fun <reified T : Any> proxy(crossinline answer: (String, Array<Any?>?) -> Any): T =
        java.lang.reflect.Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) {
            _,
            method,
            arguments ->
            answer(method.name, arguments)
        } as T

    private companion object {
        const val KEY = "screen"
    }
}
