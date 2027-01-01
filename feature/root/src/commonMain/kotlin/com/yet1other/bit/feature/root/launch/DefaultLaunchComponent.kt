package com.yet1other.bit.feature.root.launch

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.bringToFront
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.router.stack.replaceAll
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.feature.root.launch.LaunchComponent.Child
import com.yet1other.bit.feature.root.launch.LaunchComponent.Start
import com.yet1other.bit.feature.root.link.AppLink
import com.yet1other.bit.feature.root.main.RootComponent
import com.yet1other.bit.feature.wipe.WipeComponent
import kotlinx.serialization.Serializable

internal class DefaultLaunchComponent(
    componentContext: ComponentContext,
    start: Start,
    startLink: AppLink?,
) : LaunchComponent, ComponentContext by componentContext {

    private val navigation = StackNavigation<Config>()

    /** Replaced by [show]. */
    private var shown: Start = start
    private var generations = 0

    /** The last one made. */
    private var closedScreen: DefaultDatabaseClosedComponent? = null

    /** The app over the current graph. Null while the launch has no graph. */
    private val app: Start.Ready?
        get() = shown as? Start.Ready

    /**
     * The state of the whole tree, one entry of the platform's state. What was saved is always taken out of the
     * platform's state keeper, which would otherwise write it again with every save; it is used only when it belongs to
     * this graph's identity.
     */
    private val savedTree =
        componentContext.stateKeeper.consume(STATE_KEY, SerializableContainer.serializer())?.takeIf {
            app?.restoresState == true
        }
    private val treeState = StateKeeperDispatcher(savedState = savedTree)

    /**
     * For the first root of a new tree only: the newest link until there is one, also while the database is closed.
     * Saved navigation would hide it, so a restored tree is told afterwards.
     */
    private var firstRootLink: AppLink? = startLink.takeIf { savedTree == null }

    init {
        // Saved only over a graph with no wipe running, so a restored configuration is always [Config.Main].
        componentContext.stateKeeper.register(STATE_KEY, SerializableContainer.serializer()) {
            if (app?.wipe?.value == WipeState.Idle) treeState.save() else null
        }
    }

    override val stack: Value<ChildStack<*, Child>> =
        DefaultComponentContext(
                lifecycle = lifecycle,
                stateKeeper = treeState,
                instanceKeeper = instanceKeeper,
                backHandler = backHandler,
            )
            .childStack(
                source = navigation,
                serializer = Config.serializer(),
                initialConfiguration = configuration(start, generation = 0),
                childFactory = ::child,
            )

    init {
        // A restored screen has a number of the process before this one. The next ones count on from it: a number that
        // is there already is the same configuration for Decompose, and the old child would stay.
        generations =
            when (val restored = stack.value.active.configuration as Config) {
                is Config.Main -> restored.generation
                is Config.DatabaseClosed -> restored.generation
                Config.WipeUnfinished,
                Config.DatabaseNewer,
                Config.Erase -> 0
            }
        if (savedTree != null && startLink != null) openLink(startLink)
    }

    override fun openWipe() {
        root()?.openWipe() ?: openErase()
    }

    override fun openLink(link: AppLink) {
        val root = root()
        if (root != null) root.openLink(link) else firstRootLink = link
    }

    private fun root(): RootComponent? = (stack.value.active.instance as? Child.Main)?.root

    private fun openErase() {
        if (shown !is Start.Closed) return
        navigation.bringToFront(Config.Erase)
        if (shown is Start.DatabaseClosed) closedScreen?.eraseOpened()
    }

    override fun show(start: Start) {
        val before = shown
        if (start === before) return
        shown = start
        val wipeScreen = wipeScreen()
        // One that shows its erase to the end is done with: a wipe ended what it lies over, and it asks nothing more.
        val erased = wipeScreen?.model?.value?.state == WipeComponent.State.Erasing
        val erasing = wipeScreen != null && !erased
        // The screen that says it is there already, maybe with C11 over it.
        val saidAlready = before is Start.DatabaseClosed && start is Start.DatabaseClosed && before.why == start.why
        if (saidAlready && !erased) return
        // What a link names went with a wipe, and a root that was there has had its own.
        if (before !is Start.DatabaseClosed || (start as? Start.Ready)?.restoresState == false) firstRootLink = null
        val next = configuration(start, ++generations)
        // A new configuration, so the old child is destroyed and the new one starts with no saved state.
        if (erasing && start is Start.Closed) navigation.replaceAll(next, Config.Erase) else navigation.replaceAll(next)
        // Somebody is about to erase, and a try that ran opened the app under C11: it stays in front. After a wipe
        // there is nothing left to erase.
        if (erasing && start is Start.Ready && start.restoresState) root()?.openWipe()
    }

    /**
     * The C11 that is open: the launch's own, or the app's, which also the app that is closed over a damaged database
     * may have open.
     */
    private fun wipeScreen(): WipeComponent? =
        (stack.value.active.instance as? Child.Erase)?.wipe ?: root()?.wipeSlot?.value?.child?.instance

    private fun configuration(start: Start, generation: Int): Config =
        when (start) {
            is Start.Ready -> Config.Main(generation)
            is Start.WipeUnfinished -> Config.WipeUnfinished
            is Start.DatabaseNewer -> Config.DatabaseNewer
            is Start.DatabaseClosed -> Config.DatabaseClosed(generation)
        }

    private fun closed(): Start.DatabaseClosed = shown as Start.DatabaseClosed

    private fun child(config: Config, context: ComponentContext): Child =
        when (config) {
            is Config.Main -> Child.Main(checkNotNull(app) { "No app graph" }.root(context, firstRootLink))
            // Its outputs need nothing here: it cannot be left, and a finished wipe restarts (Android) or calls [show].
            Config.WipeUnfinished -> Child.WipeUnfinished((shown as Start.WipeUnfinished).wipe(context) {})
            Config.DatabaseNewer -> Child.DatabaseNewer
            is Config.DatabaseClosed ->
                Child.DatabaseClosed(
                    DefaultDatabaseClosedComponent(
                            componentContext = context,
                            why = closed().why,
                            tryAgain = { show(closed().tryAgain()) },
                            onErase = ::openErase,
                        )
                        .also { closedScreen = it },
                )
            Config.Erase ->
                Child.Erase(
                    (shown as Start.Closed).erase(context) { output ->
                        when (output) {
                            WipeComponent.Output.Close -> navigation.pop()
                            // As above: C11 stays until [show] replaces it.
                            WipeComponent.Output.Wiped -> Unit
                        }
                    },
                )
        }

    @Serializable
    private sealed interface Config {
        /** [generation] grows with each [show], so every root after a wipe is a new child. */
        @Serializable data class Main(val generation: Int) : Config

        @Serializable data object WipeUnfinished : Config

        @Serializable data object DatabaseNewer : Config

        /** [generation]: as in [Main], since a later try can find another reason. */
        @Serializable data class DatabaseClosed(val generation: Int) : Config

        @Serializable data object Erase : Config
    }

    private companion object {
        const val STATE_KEY = "launch"
    }
}
