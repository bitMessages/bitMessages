package com.yet1other.bit.feature.root.launch

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.replaceAll
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.root.RootComponent
import com.yet1other.bit.feature.root.launch.LaunchComponent.Child
import com.yet1other.bit.feature.root.launch.LaunchComponent.Start
import kotlinx.serialization.Serializable

internal class DefaultLaunchComponent(
    componentContext: ComponentContext,
    start: Start,
) : LaunchComponent, ComponentContext by componentContext {

    private val navigation = StackNavigation<Config>()

    /** The current graph's; replaced by [showApp]. Null while the launch has no graph. */
    private var rootFactory: RootComponent.Factory? = (start as? Start.Ready)?.root
    private val wipeFactory = (start as? Start.WipeUnfinished)?.wipe

    override val stack: Value<ChildStack<*, Child>> = childStack(
        source = navigation,
        serializer = Config.serializer(),
        initialConfiguration = when (start) {
            is Start.Ready -> Config.Main(generation = 0)
            is Start.WipeUnfinished -> Config.WipeUnfinished
            Start.DatabaseNewer -> Config.DatabaseNewer
        },
        // One key per kind of start: a stack saved over the app is never restored over a launch without a graph, and
        // the other way round. Each kind restores only its own configuration.
        key = "launch." + start.kind(),
        childFactory = ::child,
    )

    override fun openWipe() {
        (stack.value.active.instance as? Child.Main)?.root?.openWipe()
    }

    override fun showApp(root: RootComponent.Factory) {
        rootFactory = root
        // A new configuration, so the old root is destroyed and the new one starts with no saved state.
        val generation = (stack.value.active.configuration as? Config.Main)?.generation?.plus(1) ?: 0
        navigation.replaceAll(Config.Main(generation))
    }

    private fun child(config: Config, context: ComponentContext): Child = when (config) {
        is Config.Main -> Child.Main(checkNotNull(rootFactory) { "No app graph" }(context))
        // Its outputs need nothing here: it cannot be left, and a finished wipe restarts (Android) or calls showApp.
        Config.WipeUnfinished -> Child.WipeUnfinished(checkNotNull(wipeFactory) { "No wipe service" }(context) {})
        Config.DatabaseNewer -> Child.DatabaseNewer
    }

    private fun Start.kind(): String = when (this) {
        is Start.Ready -> "main"
        is Start.WipeUnfinished -> "wipe"
        Start.DatabaseNewer -> "newer"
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
}
