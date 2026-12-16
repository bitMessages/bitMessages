package com.yet1other.bit

import com.yet1other.bit.database.driver.DatabaseVersionCheck
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.feature.root.launch.LaunchComponent
import com.yet1other.bit.feature.wipe.WipeComponent
import com.yet1other.bit.feature.wipe.wipeComponentFactory
import com.yet1other.bit.wipe.DatabaseSwitch
import com.yet1other.bit.wipe.DefaultWipeService
import com.yet1other.bit.wipe.RadioSwitch
import kotlinx.coroutines.runBlocking

/**
 * What a launch starts, decided once before anything touches the database: the whole app, or only one screen. Without
 * [Ready] there is no graph, so nothing can reach the database, the identity, Bluetooth, the mesh service or the
 * debug links.
 */
sealed interface AppStart {
    class Ready(val graph: AppGraph) : AppStart

    /** Installing an older build over a newer database: the file is left exactly as it is. */
    data object DatabaseNewer : AppStart

    /**
     * An unfinished emergency wipe failed again: only C11's "Wipe did not finish", which cannot be left, over the same
     * wipe service. A hold that finishes the wipe goes the normal way: Android restarts, Apple resets to a new graph.
     * The marker stays until then, so a relaunch ends here too, or finishes the wipe. No graph also means no new
     * `app.db`, whose absence tells the retry to leave the kept Saved messages alone (ADR-052, wipe rule 4).
     */
    class WipeUnfinished(val wipe: WipeComponent.Factory) : AppStart
}

/**
 * What the top of the component tree shows for this start. The platform makes [LaunchComponent] from it and renders
 * it; the root component is made only inside the tree, and only when there is a graph.
 */
val AppStart.launch: LaunchComponent.Start
    get() = when (this) {
        is AppStart.Ready -> LaunchComponent.Start.Ready(graph.rootComponentFactory)
        is AppStart.WipeUnfinished -> LaunchComponent.Start.WipeUnfinished(wipe)
        AppStart.DatabaseNewer -> LaunchComponent.Start.DatabaseNewer
    }

/**
 * The launch on every platform (architecture §7.5): an unfinished wipe first, then the database [check], then the graph.
 * A resumed wipe fences the radio and seals the database like any wipe, so after one that finished the graph gets fresh
 * ones; after one that failed they stay off. Main thread, once per process.
 */
internal fun launchApp(
    wipe: DefaultWipeService,
    radios: RadioSwitch,
    databases: DatabaseSwitch,
    check: () -> DatabaseVersionCheck,
    createGraph: () -> AppGraph,
): AppStart {
    if (runBlocking { wipe.resumeIfMarked() }) {
        radios.next()
        databases.next()
    }
    if (wipe.state.value is WipeState.Failed) return AppStart.WipeUnfinished(wipeComponentFactory(wipe))
    return startApp(check(), createGraph)
}

/** [createGraph] runs only when the database can be opened. */
internal fun startApp(check: DatabaseVersionCheck, createGraph: () -> AppGraph): AppStart = when (check) {
    is DatabaseVersionCheck.NewerThanApp -> AppStart.DatabaseNewer
    DatabaseVersionCheck.CanOpen -> AppStart.Ready(createGraph())
}
