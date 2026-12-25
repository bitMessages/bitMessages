package com.yet1other.bit

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.files.followOpenFiles
import com.yet1other.bit.notifications.notifyAboutMessages
import com.yet1other.bit.permissions.androidBluetoothAccess
import com.yet1other.bit.permissions.androidNotificationAccess
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_body_needs_update
import com.yet1other.bit.resources.home_preview_voice
import com.yet1other.bit.ui.common.fileMessage
import com.yet1other.bit.ui.common.photoMessage
import com.yet1other.bit.resources.notification_new_message
import org.jetbrains.compose.resources.getString

/** Owns the app graph for the process; the activity's `LaunchComponent` takes the root factory from it. */
class BitMessageApplication : Application() {
    val bluetooth: BluetoothAccess by lazy { androidBluetoothAccess(this) }
    private val messageNotifications by lazy { AndroidMessageNotifications(this) }

    /**
     * Decided once per process, before anything touches the database (package A). Unless it is [AppStart.Ready] the
     * activity's `LaunchComponent` shows only one screen (a newer database, or a wipe that failed again) and the app
     * never reads [graph], [bluetooth] or [debugLinks], nor starts [meshService].
     */
    val start: AppStart by lazy {
        startAndroidApp(
            context = this,
            bluetooth = { bluetooth },
            notifications = { androidNotificationAccess(this) },
            radioState = meshService.radioState,
            stopMeshService = meshService::stopForWipe,
            restartApp = ::restart,
        )
            .also {
                if (it is AppStart.Ready) {
                    // A launch that finished an interrupted wipe stopped the service on the way; the new graph may run it again.
                    meshService.launchReady()
                    it.graph.followOpenFiles(meshService.radioState.inFront)
                    // Here, not in the activity: the system may start the process with none (MeshRestartReceiver).
                    it.graph.notifyAboutMessages(
                        messageNotifications,
                        inFront = meshService.radioState.inFront,
                        locked = phoneLocked(),
                        voiceMessage = { length -> getString(Res.string.home_preview_voice, length) },
                        needsUpdate = { getString(Res.string.chat_body_needs_update) },
                        photoMessage = ::photoMessage,
                        fileMessage = ::fileMessage,
                    ) {
                        getString(Res.string.notification_new_message)
                    }
                }
            }
    }

    val graph: AppGraph by lazy { (start as AppStart.Ready).graph }
    internal val meshService = MeshServiceHost(this)
    val debugLinks: (String) -> Unit by lazy { BuildMode.debugLinks(graph) }

    /**
     * After an emergency wipe: a new process on C1. The old one holds the wiped identity in memory and a mesh runtime
     * that has no stop yet, so it ends here. MeshService was stopped at the start of the wipe; if the system still
     * restarts it (sticky), the new process finds no identity and the service stops at once.
     */
    private fun restart() {
        startActivity(Intent.makeRestartActivityTask(ComponentName(this, MainActivity::class.java)))
        Runtime.getRuntime().exit(0)
    }
}
