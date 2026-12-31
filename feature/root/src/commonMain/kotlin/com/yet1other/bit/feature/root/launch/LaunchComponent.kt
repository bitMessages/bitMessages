package com.yet1other.bit.feature.root.launch

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.feature.root.link.AppLink
import com.yet1other.bit.feature.root.main.RootComponent
import com.yet1other.bit.feature.wipe.WipeComponent
import kotlinx.coroutines.flow.StateFlow

/**
 * The top of the component tree (architecture §7.5). The launch decides its [Start] once, before anything touches the
 * database; the stack then holds one screen: the app ([Child.Main]), C11 alone when an unfinished wipe failed again at
 * launch ([Child.WipeUnfinished]), the screen that says the database was saved by a newer build
 * ([Child.DatabaseNewer]), or the one that says it cannot be opened or is damaged ([Child.DatabaseClosed]). The
 * [RootComponent] comes from the app graph and is made only for [Child.Main], so without [Start.Ready] nothing in the
 * tree can reach the graph, the database or the radio.
 *
 * Saved state never outlives its identity: the tree is saved only over a graph with no wipe running, and restored only
 * when [Start.Ready.restoresState] says so. Any other launch drops what the system kept.
 *
 * The platform entry points (MainActivity, AppRoot) make this one component and render it; they choose no screen.
 */
interface LaunchComponent : BackHandlerOwner {
    val stack: Value<ChildStack<*, Child>>

    /**
     * The Android app shortcut and the iOS quick action: C11 over whatever is shown. After an unfinished wipe it is
     * there already.
     */
    fun openWipe()

    /**
     * A tap on a notification in a running app (ADR-057): it opens what [link] names. While the database is closed the
     * newest one waits for the app.
     */
    fun openLink(link: AppLink)

    /**
     * The launch has another answer than the one it started with; the same one again changes nothing. A new root takes
     * the place of whatever was shown, with nothing of an old root kept, and from here on its state is the one that is
     * saved. This happens when a later try opened the database, and on Apple platforms after a wipe that finished,
     * since there is no process restart: the new root is on C1. A database that is found damaged puts
     * [Child.DatabaseClosed] in the place of the root.
     */
    fun show(start: Start)

    sealed class Child {
        class Main(val root: RootComponent) : Child()

        /** "Wipe did not finish", which cannot be left: a hold that finishes the wipe leads on as any wipe does. */
        class WipeUnfinished(val wipe: WipeComponent) : Child()

        data object DatabaseNewer : Child()

        class DatabaseClosed(val component: DatabaseClosedComponent) : Child()

        /**
         * "Erase and start over" or the shortcut, over [DatabaseClosed] or [DatabaseNewer]: C11 with its hold. Close
         * goes back; once a step has failed there is no way back.
         */
        class Erase(val wipe: WipeComponent) : Child()
    }

    /** What the launch found, decided before anything touches the database. */
    sealed interface Start {
        /**
         * [wipe] is the state of the graph's wipe service: while it is not Idle nothing is saved. [restoresState] is
         * false when the launch finished a wipe first: what the system saved is then from the wiped identity.
         */
        class Ready(
            val root: RootComponent.Factory,
            val wipe: StateFlow<WipeState>,
            val restoresState: Boolean = true,
        ) : Start

        /**
         * The wipe service only: no graph exists. The wipe has failed again, or the launch still runs it and [show]
         * gets what comes next.
         */
        class WipeUnfinished(val wipe: WipeComponent.Factory) : Start

        /** No graph, and an emergency wipe is still possible: [erase] is C11 over the wipe service. */
        sealed interface Closed : Start {
            val erase: WipeComponent.Factory
        }

        /** The screen itself offers no [erase]: nothing is wrong with the data. */
        class DatabaseNewer(override val erase: WipeComponent.Factory) : Closed

        /**
         * No graph: the database cannot be opened, or was found damaged. The screen itself offers [erase] only where
         * the data is lost. [tryAgain] opens once more and gives the answer to [show]; it gives this one again when
         * nothing changed.
         */
        class DatabaseClosed(
            val why: DatabaseClosedComponent.Why,
            override val erase: WipeComponent.Factory,
            val tryAgain: suspend () -> Start,
        ) : Closed
    }
}

/**
 * Made by the platform before any app graph exists, so not through Metro. Main thread. [startLink] is what the app was
 * started with (ADR-057): the first root gets it through its factory, also when the database opens only at a later try.
 * A wipe ends it.
 */
fun launchComponent(
    componentContext: ComponentContext,
    start: LaunchComponent.Start,
    startLink: AppLink? = null,
): LaunchComponent = DefaultLaunchComponent(componentContext, start, startLink)
