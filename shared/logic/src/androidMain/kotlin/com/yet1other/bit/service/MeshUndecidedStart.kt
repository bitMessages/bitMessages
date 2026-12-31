package com.yet1other.bit.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.yet1other.bit.common.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The mesh service the system asked for, or restarted, while [MeshSystemStart] has not answered yet. The service is in
 * the foreground at once, inside the time of the broadcast, and holds the process for the launch: at the boot it can
 * take half a minute, and a process without a service is frozen before that. Go keeps the service, every other answer
 * stops it, unless the app took it over meanwhile ([MeshServiceController.wanted]).
 *
 * Main thread only.
 */
class MeshUndecidedStart(
    private val scope: CoroutineScope,
    private val controller: MeshServiceController,
    private val decide: suspend () -> MeshSystemStart.Result,
    private val wiping: () -> Boolean,
) {
    private var waiting: Job? = null
    private var stopWaiting: (() -> Unit)? = null

    /**
     * Asks the system for the service. False when it refused, and then nothing is remembered: the next time the app
     * opens the service is asked for as usual.
     */
    fun request(start: () -> Unit): Boolean =
        try {
            start()
            true
        } catch (e: IllegalStateException) {
            refused(e)
        } catch (e: SecurityException) {
            refused(e)
        }

    private fun refused(cause: Exception): Boolean {
        Log.w(TAG, "start by the system refused: ${cause::class.simpleName}")
        return false
    }

    /**
     * The service is in the foreground. [keep] on Go; [stop] on every other answer and at a wipe. [stop] must not end a
     * service with a later start still on its way (`stopSelf(startId)`).
     */
    fun arrived(keep: () -> Unit, stop: () -> Unit) {
        waiting?.cancel()
        waiting = null
        stopWaiting = null
        if (wiping()) return stop()
        stopWaiting = stop
        waiting = scope.launch {
            val result = decide()
            Log.i(TAG, "start by the system: ${result.name}")
            stopWaiting = null
            when {
                result == MeshSystemStart.Result.Go -> {
                    controller.adopt()
                    keep()
                }
                !controller.wanted -> stop()
            }
        }
    }

    /** Emergency wipe, step 1: the waiting service stops now. */
    fun abandon() {
        waiting?.cancel()
        waiting = null
        stopWaiting?.invoke()
        stopWaiting = null
    }

    private companion object {
        const val TAG = "MeshService"
    }
}

/**
 * The Bluetooth permissions a `connectedDevice` service needs, read without the launch and without anything it builds.
 * Below Android 12 they are granted with the install.
 */
fun bluetoothServicePermitted(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        listOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE,
            )
            .all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
