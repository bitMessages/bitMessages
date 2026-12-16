package com.yet1other.bit.feature.root.launch

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.feature.root.RootComponent
import com.yet1other.bit.feature.wipe.WipeComponent

/**
 * The top of the component tree (architecture §7.5). The launch decides its [Start] once, before anything touches the
 * database; the stack then holds one screen: the app ([Child.Main]), C11 alone when an unfinished wipe failed again
 * at launch ([Child.WipeUnfinished]), or the screen that says the database was saved by a newer build
 * ([Child.DatabaseNewer]). The [RootComponent] comes from the app graph and is made only for [Child.Main], so without
 * [Start.Ready] nothing in the tree can reach the graph, the database or the radio.
 *
 * The platform entry points (MainActivity, AppRoot) make this one component and render it; they choose no screen.
 */
interface LaunchComponent : BackHandlerOwner {
    val stack: Value<ChildStack<*, Child>>

    /** The Android app shortcut and the iOS quick action: C11 over the app. The other screens have none to open. */
    fun openWipe()

    /**
     * Apple platforms, after a wipe that finished: there is no process restart, so a new root over the new graph's
     * [root] factory takes the place of whatever was shown, on C1 with nothing of the old root kept.
     */
    fun showApp(root: RootComponent.Factory)

    sealed class Child {
        class Main(val root: RootComponent) : Child()

        /** "Wipe did not finish", which cannot be left: a hold that finishes the wipe leads on as any wipe does. */
        class WipeUnfinished(val wipe: WipeComponent) : Child()

        data object DatabaseNewer : Child()
    }

    /** What the launch found, decided before anything touches the database. */
    sealed interface Start {
        class Ready(val root: RootComponent.Factory) : Start

        /** The wipe service only: no graph exists. */
        class WipeUnfinished(val wipe: WipeComponent.Factory) : Start

        data object DatabaseNewer : Start
    }
}

/** Made by the platform before any app graph exists, so not through Metro. Main thread. */
fun launchComponent(componentContext: ComponentContext, start: LaunchComponent.Start): LaunchComponent =
    DefaultLaunchComponent(componentContext, start)
