package com.yet1other.bit

import android.app.Application
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.di.createAndroidAppGraph

/** Owns the app graph for the process; activities take the root factory from it. */
class BitMessageApplication : Application() {
    val bluetooth: AndroidBluetoothAccess by lazy { AndroidBluetoothAccess(this) }
    val graph: AppGraph by lazy { createAndroidAppGraph(this, bluetooth) }
    internal val meshService = MeshServiceHost(this)
    val debugLinks: (String) -> Unit by lazy { BuildMode.debugLinks(graph) }
}
