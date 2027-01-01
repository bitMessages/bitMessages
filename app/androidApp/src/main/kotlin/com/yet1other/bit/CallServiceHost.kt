package com.yet1other.bit

import android.content.Intent
import com.yet1other.bit.service.MeshServiceController
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Runs [CallService] from the moment the user calls, accepts or joins to the end of the call. All happen in an app that
 * is in front, where Android allows a service with the microphone; one that it refuses all the same is asked for again
 * when the app comes back, as the service of the mesh is. Main thread only.
 */
internal class CallServiceHost(private val app: BitMessageApplication) {
    private val scope = MainScope()
    private var service: CallService? = null
    private var following: Job? = null

    private val controller =
        MeshServiceController(
            start = { app.startForegroundService(Intent(app, CallService::class.java)) },
            // Still on its way: [onStartCommand] stops it, since the system wants startForeground first.
            stop = { service?.stopSelf() },
        )

    /** The graph is there. */
    fun follow() {
        following?.cancel()
        following = scope.launch {
            combine(app.graph.ongoingCalls.callInBackground, app.meshService.radioState.inFront) { call, inFront ->
                    (call != null) to inFront
                }
                .collect { (held, inFront) ->
                    controller.update(meshRunning = held, inForeground = inFront, permitted = true)
                }
        }
    }

    fun onStartCommand(started: CallService, startId: Int, goForeground: () -> Unit) {
        val shown = controller.attempt(goForeground)
        if (shown && controller.wanted) service = started else started.stopSelf(startId)
    }

    fun onDestroy(stopped: CallService) {
        if (service === stopped) service = null
    }
}
