package com.yet1other.bit.feature.root.launch

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.replaceAll
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.feature.root.RootComponent
import com.yet1other.bit.feature.root.launch.LaunchComponent.Child
import com.yet1other.bit.feature.root.launch.LaunchComponent.Start
import com.yet1other.bit.feature.root.link.AppLink
import kotlinx.serialization.Serializable

internal class DefaultLaunchComponent(
    componentContext: ComponentContext,
    start: Start,
    startLink: AppLink?,
) : LaunchComponent, ComponentContext by componentContext {

    private val navigation = StackNavigation<Config>()

    /** The app over the current graph; replaced by [showApp]. Null while the launch has no graph. */
    private var app: Start.Ready? = start as? Start.Ready
    private val wipeFactory = (start as? Start.WipeUnfinished)?.wipe

    /**
     * The state of the whole tree, one entry of the platform's state. What was saved is always taken out of the
     * platform's state keeper, which would otherwise write it again with every save; it is used only when it belongs
     * to this graph's identity.
     */
    private val savedTree = componentContext.stateKeeper.consume(STATE_KEY, SerializableContainer.serializer())
        ?.takeIf { app?.restoresState == true }
    private val treeState = StateKeeperDispatcher(savedState = savedTree)

    /** For the first root of a new tree only. Saved navigation would hide it, so a restored tree is told afterwards. */
    private var firstRootLink: AppLink? = startLink.takeIf { app != null && savedTree == null }

    init {
        // Saved only over a graph with no wipe running, so a restored configuration is always [Config.Main].
        componentContext.stateKeeper.register(STATE_KEY, SerializableContainer.serializer()) {
            if (app?.wipe?.value == WipeState.Idle) treeState.save() else null
        }
    }

    override val stack: Value<ChildStack<*, Child>> = DefaultComponentContext(
        lifecycle = lifecycle,
        stateKeeper = treeState,
        instanceKeeper = instanceKeeper,
        backHandler = backHandler,
    ).childStack(
        source = navigation,
        serializer = Config.serializer(),
        initialConfiguration = when (start) {
            is Start.Ready -> Config.Main(generation = 0)
            is Start.WipeUnfinished -> Config.WipeUnfinished
            Start.DatabaseNewer -> Config.DatabaseNewer
        },
        childFactory = ::child,
    )

    init {
        if (savedTree != null && startLink != null) openLink(startLink)
    }

    override fun openWipe() {
        root()?.openWipe()
    }

    override fun openLink(link: AppLink) {
        root()?.openLink(link)
    }

    private fun root(): RootComponent? = (stack.value.active.instance as? Child.Main)?.root

    override fun showApp(app: Start.Ready) {
        this.app = app
        firstRootLink = null
        // A new configuration, so the old root is destroyed and the new one starts with no saved state.
        val generation = (stack.value.active.configuration as? Config.Main)?.generation?.plus(1) ?: 0
        navigation.replaceAll(Config.Main(generation))
    }

    private fun child(config: Config, context: ComponentContext): Child = when (config) {
        is Config.Main -> Child.Main(checkNotNull(app) { "No app graph" }.root(context, firstRootLink))
        // Its outputs need nothing here: it cannot be left, and a finished wipe restarts (Android) or calls showApp.
        Config.WipeUnfinished -> Child.WipeUnfinished(checkNotNull(wipeFactory) { "No wipe service" }(context) {})
        Config.DatabaseNewer -> Child.DatabaseNewer
    }

    @Serializable
    private sealed interface Config {
        /** [generation] grows with each [showApp], so every root after a wipe is a new child. */
        @Serializable
        data class Main(val generation: Int) : Config

        @Serializable
        data object WipeUnfinished : Config

        @Serializable
        data object DatabaseNewer : Config
    }

    private companion object {
        const val STATE_KEY = "launch"
    }
}
