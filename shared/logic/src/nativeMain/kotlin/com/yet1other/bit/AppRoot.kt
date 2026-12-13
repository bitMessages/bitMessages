package com.yet1other.bit

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.yet1other.bit.database.driver.nativeDatabaseVersionCheck
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.di.createNativeAppGraph
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.feature.root.RootComponent
import com.yet1other.bit.transport.radio.BleRadio
import platform.Foundation.NSCoder

/**
 * The graph, the root component and its saved state for an Apple app. The platform entry point passes the
 * app's [lifecycle] (iOS: `ApplicationLifecycle()`), how to make its [radio] and [bluetooth], calls [start] at launch,
 * forwards the system's state restoration to [saveState] / [restoreState] and reads [component] once the UI is
 * created. The UI drives [backDispatcher] with its back gesture; Apple platforms have no system back of their own.
 *
 * The database check runs first (package A). When the file was saved by a newer build, [databaseNewer] is true:
 * no graph, radio or Bluetooth access is made, [start] and [openUrl] do nothing, and the UI shows only the
 * newer-database screen instead of [component].
 */
class AppRoot(private val lifecycle: Lifecycle, radio: () -> BleRadio, bluetooth: () -> BluetoothAccess) {

    private val graph: AppGraph? =
        when (val start = startApp(nativeDatabaseVersionCheck()) { createNativeAppGraph(radio(), bluetooth()) }) {
            is AppStart.Ready -> start.graph
            AppStart.DatabaseNewer -> null
        }
    private val debugLinks: (String) -> Unit = graph?.let(BuildMode::debugLinks) ?: {}
    private var stateKeeper = StateKeeperDispatcher(savedState = null)

    /** The newer-database screen replaces the whole app; [component] must not be read then. */
    val databaseNewer: Boolean get() = graph == null

    val backDispatcher: BackDispatcher = BackDispatcher()

    val component: RootComponent by lazy {
        val graph = checkNotNull(graph) { "No root component over a newer database" }
        graph.rootComponentFactory(DefaultComponentContext(lifecycle = lifecycle, stateKeeper = stateKeeper, backHandler = backDispatcher))
    }

    /** Reads the identity; the mesh starts once it exists and Bluetooth is allowed (foreground only until M8). */
    fun start() {
        graph?.identityRepository
    }

    /** Debug builds: `bitmessage://debug/...` links of the device tests. Others, and a newer database: ignored. */
    fun openUrl(url: String) = debugLinks(url)

    fun saveState(coder: NSCoder) = save(coder, stateKeeper.save())

    fun restoreState(coder: NSCoder) {
        stateKeeper = StateKeeperDispatcher(savedState = restore(coder))
    }
}
