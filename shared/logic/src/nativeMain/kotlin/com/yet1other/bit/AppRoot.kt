package com.yet1other.bit

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.yet1other.bit.database.driver.nativeDatabaseVersionCheck
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.di.createNativeAppGraph
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.feature.root.RootComponent
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.vault.SecretStore
import com.yet1other.bit.vault.nativeSecretStore
import com.yet1other.bit.wipe.AppWipeSteps
import com.yet1other.bit.wipe.DefaultWipeService
import com.yet1other.bit.wipe.NativePlatformWipe
import com.yet1other.bit.wipe.RadioSwitch
import com.yet1other.bit.wipe.fileWipeMarker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSCoder

/**
 * The graph, the root component and its saved state for an Apple app. The platform entry point passes the
 * app's [lifecycle] (iOS: `ApplicationLifecycle()`), how to make its [radio] and [bluetooth], calls [start] at launch,
 * forwards the system's state restoration to [saveState] / [restoreState] and renders [component] once the UI is
 * created. The UI drives [backDispatcher] with its back gesture; Apple platforms have no system back of their own.
 *
 * An unfinished emergency wipe is finished first (architecture §7.5), then the database check runs (package A). When
 * the file was saved by a newer build, [databaseNewer] is true: no graph, radio or Bluetooth access is made, [start],
 * [openUrl] and [openWipe] do nothing, and the UI shows only the newer-database screen instead of [component].
 *
 * After a wipe the app does not quit (Apple forbids it, and App Review rejects apps that do): the radio of the old
 * graph is switched off, a new graph is built over the same secret store, and [component] changes to a new root on
 * C1. The old graph's mesh runtime stays in memory, cut off from the radio, until the process ends: interim until
 * `MeshRuntime.stop()` exists.
 */
class AppRoot(private val lifecycle: Lifecycle, radio: () -> BleRadio, private val bluetooth: () -> BluetoothAccess) {

    private val secrets: SecretStore = nativeSecretStore()
    private val radios = RadioSwitch(radio, CoroutineScope(SupervisorJob() + Dispatchers.Default))
    private val wipe = DefaultWipeService(
        marker = fileWipeMarker(NativePlatformWipe.markerPath()),
        steps = AppWipeSteps(secrets, radios, NativePlatformWipe()),
        scope = MainScope(),
        afterWipe = ::reset,
    )

    private var graph: AppGraph? = run {
        runBlocking { wipe.resumeIfMarked() }
        when (val start = startApp(nativeDatabaseVersionCheck()) { newGraph(radios.current()) }) {
            is AppStart.Ready -> start.graph
            AppStart.DatabaseNewer -> null
        }
    }
    private var debugLinks: (String) -> Unit = graph?.let(BuildMode::debugLinks) ?: {}
    private var stateKeeper = StateKeeperDispatcher(savedState = null)
    private var rootLifecycle: LifecycleRegistry? = null

    /** The newer-database screen replaces the whole app; [component] must not be read then. */
    val databaseNewer: Boolean get() = graph == null

    val backDispatcher: BackDispatcher = BackDispatcher()

    /** The root on screen: one per graph, a new one after an emergency wipe. */
    val component: Value<RootComponent> get() = roots

    private val roots: MutableValue<RootComponent> by lazy { MutableValue(newRoot()) }

    /** Reads the identity; the mesh starts once it exists and Bluetooth is allowed (foreground only until M8). */
    fun start() {
        graph?.identityRepository
    }

    /** Debug builds: `bitmessage://debug/...` links of the device tests. Others, and a newer database: ignored. */
    fun openUrl(url: String) = debugLinks(url)

    /** The Home Screen quick action "Emergency wipe": C11 (architecture §7.4). */
    fun openWipe() {
        if (!databaseNewer) component.value.openWipe()
    }

    fun saveState(coder: NSCoder) = save(coder, stateKeeper.save())

    fun restoreState(coder: NSCoder) {
        stateKeeper = StateKeeperDispatcher(savedState = restore(coder))
    }

    private fun newGraph(radio: BleRadio): AppGraph = createNativeAppGraph(radio, bluetooth(), secrets, wipe)

    /** A root with a lifecycle of its own that follows the app's, so a wipe can destroy it alone. */
    private fun newRoot(): RootComponent {
        val graph = checkNotNull(graph) { "No root component over a newer database" }
        val rootLifecycle = LifecycleRegistry().also { lifecycle.subscribe(it) }
        this.rootLifecycle = rootLifecycle
        return graph.rootComponentFactory(
            DefaultComponentContext(lifecycle = rootLifecycle, stateKeeper = stateKeeper, backHandler = backDispatcher),
        )
    }

    /** After a finished wipe (main thread): a new graph over the new radio generation and a new root on C1. */
    private fun reset() {
        val fresh = newGraph(radios.next())
        graph = fresh
        debugLinks = BuildMode.debugLinks(fresh)
        stateKeeper = StateKeeperDispatcher(savedState = null)
        val old = rootLifecycle
        roots.value = newRoot()
        old?.let {
            lifecycle.unsubscribe(it)
            it.destroy()
        }
        fresh.identityRepository
    }
}
