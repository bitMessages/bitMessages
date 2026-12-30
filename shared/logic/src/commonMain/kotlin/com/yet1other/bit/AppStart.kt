package com.yet1other.bit

import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.feature.root.launch.LaunchComponent
import com.yet1other.bit.feature.wipe.WipeComponent

/**
 * What a launch starts, decided by [AppLauncher] before anything touches the database: the whole app, or only one
 * screen. [Opening] until then. Without [Ready] there is no graph, so nothing can reach the database, the identity,
 * Bluetooth, the mesh service or the debug links.
 */
sealed interface AppStart {
    /**
     * What the top of the component tree shows for this start. The platform makes [LaunchComponent] from it and renders
     * it; the root component is made only inside the tree, and only when there is a graph. Null while there is nothing
     * to show: no tree is made then, and one that is there stays as it is.
     */
    val launch: LaunchComponent.Start?

    /**
     * No answer yet. The splash stays, unless the launch finishes a wipe that takes long: then [launch] is C11 at its
     * work. After a wipe in a process that goes on (Apple) it is the time until the next app, with C11 in front still.
     */
    class Opening(override val launch: LaunchComponent.Start.WipeUnfinished? = null) : AppStart

    /** Every other one: something to show, and the launch waits for nothing. */
    sealed interface Answer : AppStart {
        override val launch: LaunchComponent.Start
    }

    /**
     * [restoresState] is false after a resumed wipe that finished: the system's saved state is the wiped identity's.
     */
    class Ready(val graph: AppGraph, val restoresState: Boolean = true) : Answer {
        /** One object, by which the tree knows that it shows this app already. */
        override val launch =
            LaunchComponent.Start.Ready(graph.rootComponentFactory, graph.wipeService.state, restoresState)
    }

    /** Installing an older build over a newer database: the file is left exactly as it is. */
    class DatabaseNewer(override val launch: LaunchComponent.Start.DatabaseNewer) : Answer

    /**
     * An unfinished emergency wipe failed again: only C11's "Wipe did not finish", which cannot be left, over the same
     * wipe service. A hold that finishes the wipe goes the normal way: Android restarts, Apple resets to a new graph.
     * The marker stays until then, so a relaunch ends here too, or finishes the wipe. No graph also means no new
     * `app.db`, whose absence tells the retry to leave the kept Saved messages alone (ADR-052, wipe rule 4).
     */
    class WipeUnfinished(val wipe: WipeComponent.Factory) : Answer {
        override val launch = LaunchComponent.Start.WipeUnfinished(wipe)
    }

    /**
     * The database cannot be opened, now or ever (ADR-006 §4), or it was found damaged while the app ran over it. It
     * and its key stay as they are, and [AppLauncher] can try again.
     */
    class DatabaseClosed(override val launch: LaunchComponent.Start.DatabaseClosed) : Answer {
        /** The phone only does not give the data now, so the app asks again by itself. */
        val opensLater: Boolean
            get() = launch.why.passes
    }
}
