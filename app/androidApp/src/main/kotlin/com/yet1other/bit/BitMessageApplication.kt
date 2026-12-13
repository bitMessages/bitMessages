package com.yet1other.bit

import android.app.Application
import com.yet1other.bit.di.AppGraph

/** Owns the app graph for the process; activities take the root factory from it. */
class BitMessageApplication : Application() {
    val bluetooth: AndroidBluetoothAccess by lazy { AndroidBluetoothAccess(this) }

    /**
     * Decided once per process, before anything touches the database (package A). With
     * [AppStart.DatabaseNewer] the activity shows only the newer-database screen and never reads [graph],
     * [bluetooth], [meshService] or [debugLinks].
     */
    val start: AppStart by lazy { startAndroidApp(this) { bluetooth } }

    val graph: AppGraph by lazy { (start as AppStart.Ready).graph }
    internal val meshService = MeshServiceHost(this)
    val debugLinks: (String) -> Unit by lazy { BuildMode.debugLinks(graph) }
}
