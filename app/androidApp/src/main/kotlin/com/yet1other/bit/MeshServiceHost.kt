package com.yet1other.bit

import android.content.Intent
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.messaging.RuntimeMode
import com.yet1other.bit.service.MeshServiceController
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Connects [MeshServiceController] to the process: the mode of the mesh, the started activities and the Bluetooth
 * permission go in, [MeshService] comes out. Main thread only.
 */
internal class MeshServiceHost(private val app: BitMessageApplication) {
    private val scope = MainScope()
    private val startedActivities = MutableStateFlow(0)
    private var observing: Job? = null
    private var service: MeshService? = null

    private val controller = MeshServiceController(
        start = { app.startForegroundService(Intent(app, MeshService::class.java)) },
        // No service here yet: the start is still on its way. Stopping it now would crash the app (the system wants
        // startForeground after every startForegroundService), so [onStartCommand] stops it when it arrives.
        stop = { service?.stopSelf() },
    )

    /** The first one starts to observe, so a process without an activity never builds the graph for the service. */
    fun activityStarted() {
        startedActivities.value++
        if (observing == null) observing = scope.launch {
            combine(app.graph.meshRuntime.mode, startedActivities, app.bluetooth.permission) { mode, started, permission ->
                controller.update(
                    meshRunning = mode == RuntimeMode.Foreground,
                    inForeground = started > 0,
                    // LocationOff (Android 10 and 11): the permission is granted, only scans have to wait.
                    permitted = permission == BluetoothPermission.Granted || permission == BluetoothPermission.LocationOff,
                )
            }.collect {}
        }
    }

    fun activityStopped() {
        startedActivities.value--
    }

    /**
     * Emergency wipe, step 1: the service stops and no longer follows the mesh (its radio is switched off and the
     * process restarts next). A start still on its way stops itself in [onStartCommand].
     */
    fun stopForWipe() {
        observing?.cancel()
        observing = Job().apply { cancel() }
        controller.update(meshRunning = false, inForeground = false, permitted = false)
    }

    /** [goForeground] always comes first, the decision to stop after it (see the stop of the controller). */
    fun onStartCommand(started: MeshService, startId: Int, goForeground: () -> Unit) {
        val shown = controller.attempt(goForeground)
        if (shown && controller.wanted) service = started else started.stopSelf(startId)
    }

    fun onDestroy(stopped: MeshService) {
        if (service === stopped) service = null
    }
}
