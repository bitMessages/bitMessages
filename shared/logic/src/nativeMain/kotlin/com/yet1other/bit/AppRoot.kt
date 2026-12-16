package com.yet1other.bit

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.Lifecycle
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.yet1other.bit.database.driver.nativeDatabaseDriverFactory
import com.yet1other.bit.database.driver.nativeDatabaseVersionCheck
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.di.createNativeAppGraph
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.feature.root.RootComponent
import com.yet1other.bit.feature.wipe.WipeComponent
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.vault.SecretStore
import com.yet1other.bit.vault.nativeSecretStore
import com.yet1other.bit.wipe.AppWipeSteps
import com.yet1other.bit.wipe.DatabaseSwitch
import com.yet1other.bit.wipe.SavedKeep
import com.yet1other.bit.wipe.DefaultWipeService
import com.yet1other.bit.wipe.NativePlatformWipe
import com.yet1other.bit.wipe.RadioSwitch
import com.yet1other.bit.wipe.fileWipeMarker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import platform.Foundation.NSCoder

/**
 * The graph, the root component and its saved state for an Apple app. The platform entry point passes the
 * app's [lifecycle] (iOS: `ApplicationLifecycle()`), how to make its [radio] and [bluetooth], calls [start] at launch,
 * forwards the system's state restoration to [saveState] / [restoreState] and renders [screen] once the UI is
 * created. The UI drives [backDispatcher] with its back gesture; Apple platforms have no system back of their own.
 *
 * An unfinished emergency wipe is finished first (architecture §7.5), then the database check runs (package A). When
 * the wipe fails again, or the file was saved by a newer build, no graph, radio or Bluetooth access is made, [start],
 * [openUrl] and [openWipe] do nothing, and [screen] is only the one screen that says so. From the unfinished wipe a hold
 * that finishes it leads on as any wipe does.
 *
 * After a wipe the app does not quit (Apple forbids it, and App Review rejects apps that do): the radio of the old
 * graph is switched off and its database sealed before the files go, a new graph is built over the same secret store,
 * and [screen] changes to a new root on C1. The old graph's mesh runtime and repositories stay in memory until the
 * process ends, cut off from the radio and from every database file, the new `app.db` included: a call they make
 * ends with a cancellation (review of PR 13, finding 1). Interim until `MeshRuntime.stop()` exists.
 */
class AppRoot(private val lifecycle: Lifecycle, radio: () -> BleRadio, private val bluetooth: () -> BluetoothAccess) {

    private val secrets: SecretStore = nativeSecretStore()
    private val radios = RadioSwitch(radio, CoroutineScope(SupervisorJob() + Dispatchers.Default))
    private val databases = DatabaseSwitch()
    private val marker = fileWipeMarker(NativePlatformWipe.markerPath())
    private val keep = SavedKeep(secrets, CoroutineScope(SupervisorJob() + Dispatchers.Default), wipePending = marker::exists)
    private val wipe = DefaultWipeService(
        marker = marker,
        steps = AppWipeSteps(secrets, radios, databases, keep, NativePlatformWipe()),
        scope = MainScope(),
        afterWipe = ::reset,
    )

    private var start: AppStart =
        launchApp(wipe, radios, databases, check = ::nativeDatabaseVersionCheck, createGraph = ::newGraph)
    private val graph: AppGraph? get() = (start as? AppStart.Ready)?.graph
    private var debugLinks: (String) -> Unit = graph?.let(BuildMode::debugLinks) ?: {}
    private var stateKeeper = StateKeeperDispatcher(savedState = null)
    private var screenLifecycle: LifecycleRegistry? = null

    val backDispatcher: BackDispatcher = BackDispatcher()

    /** What is on screen: one root per graph, a new one after an emergency wipe; or the one screen of a launch without. */
    val screen: Value<AppScreen> get() = screens

    private val screens: MutableValue<AppScreen> by lazy { MutableValue(newScreen()) }

    /** Reads the identity; the mesh starts once it exists and Bluetooth is allowed (foreground only until M8). */
    fun start() {
        graph?.identityRepository
    }

    /** Debug builds: `bitmessage://debug/...` links of the device tests. Others, and a launch without a graph: ignored. */
    fun openUrl(url: String) = debugLinks(url)

    /** The Home Screen quick action "Emergency wipe": C11 (architecture §7.4). Already there after a failed resume. */
    fun openWipe() {
        (screen.value as? AppScreen.Main)?.root?.openWipe()
    }

    fun saveState(coder: NSCoder) = save(coder, stateKeeper.save())

    fun restoreState(coder: NSCoder) {
        stateKeeper = StateKeeperDispatcher(savedState = restore(coder))
    }

    /** A graph over the current radio generation and database gate. */
    private fun newGraph(): AppGraph = createNativeAppGraph(
        radio = radios.current(),
        bluetooth = bluetooth(),
        database = databases.current(nativeDatabaseDriverFactory()),
        secrets = secrets,
        wipe = wipe,
    ).also { keep.attach(it.savedMessages) }

    /** A screen whose component has a lifecycle of its own that follows the app's, so a wipe can destroy it alone. */
    private fun newScreen(): AppScreen = when (val start = start) {
        is AppStart.Ready -> AppScreen.Main(
            start.graph.rootComponentFactory(
                DefaultComponentContext(lifecycle = newLifecycle(), stateKeeper = stateKeeper, backHandler = backDispatcher),
            ),
        )
        // Not on backDispatcher: C11 takes every back, and the next root's back must not meet it there.
        is AppStart.WipeUnfinished -> AppScreen.WipeUnfinished(start.wipe(DefaultComponentContext(newLifecycle())) {})
        AppStart.DatabaseNewer -> AppScreen.DatabaseNewer
    }

    private fun newLifecycle() = LifecycleRegistry().also {
        lifecycle.subscribe(it)
        screenLifecycle = it
    }

    /**
     * After a finished wipe (main thread): a new graph over a new radio generation and a new database gate, and a new
     * root on C1. The old graph's radio was fenced and its database sealed in the wipe's first step.
     */
    private fun reset() {
        radios.next()
        databases.next()
        val fresh = newGraph()
        start = AppStart.Ready(fresh)
        debugLinks = BuildMode.debugLinks(fresh)
        stateKeeper = StateKeeperDispatcher(savedState = null)
        val old = screenLifecycle
        screens.value = newScreen()
        old?.let {
            lifecycle.unsubscribe(it)
            it.destroy()
        }
        fresh.identityRepository
    }
}

/** What an Apple app shows (see [AppStart]). */
sealed interface AppScreen {
    class Main(val root: RootComponent) : AppScreen

    /** Only C11's failed state, until a hold finishes the wipe. */
    class WipeUnfinished(val wipe: WipeComponent) : AppScreen

    data object DatabaseNewer : AppScreen
}
