package com.yet1other.bit

import com.yet1other.bit.database.driver.DatabaseVersionCheck
import com.yet1other.bit.di.AppGraph

/**
 * What a launch starts, decided once before anything touches the database: the whole app, or only the screen that
 * says the database was saved by a newer build. With [DatabaseNewer] there is no graph, so nothing can reach the
 * database, the identity, Bluetooth, the mesh service or the debug links.
 */
sealed interface AppStart {
    class Ready(val graph: AppGraph) : AppStart

    /** Installing an older build over a newer database: the file is left exactly as it is. */
    data object DatabaseNewer : AppStart
}

/** [createGraph] runs only when the database can be opened. */
internal fun startApp(check: DatabaseVersionCheck, createGraph: () -> AppGraph): AppStart = when (check) {
    is DatabaseVersionCheck.NewerThanApp -> AppStart.DatabaseNewer
    DatabaseVersionCheck.CanOpen -> AppStart.Ready(createGraph())
}
