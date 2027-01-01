package com.yet1other.bit

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.domain.call.CallsSwitch
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.files.followOpenFiles
import com.yet1other.bit.notifications.MessageActions
import com.yet1other.bit.notifications.call.CallNotifier
import com.yet1other.bit.notifications.call.GroupCallNotifier
import com.yet1other.bit.notifications.call.announceCalls
import com.yet1other.bit.notifications.call.announceGroupCalls
import com.yet1other.bit.notifications.notifyAboutMessages
import com.yet1other.bit.permissions.androidBluetoothAccess
import com.yet1other.bit.permissions.androidNotificationAccess
import com.yet1other.bit.ui.common.AppNotificationTexts

/** Owns the app graph for the process; the activity's `LaunchComponent` takes the root factory from it. */
class BitMessageApplication : Application() {
    val bluetooth: BluetoothAccess by lazy { androidBluetoothAccess(this) }
    internal val messageNotifications by lazy { AndroidMessageNotifications(this) }
    internal val callNotifications by lazy { AndroidCallNotifications(this) { graph.randomBytes } }

    /** "Reply" and "Mark as read" of a notification ([MessageActionReceiver]). Null while there is no graph. */
    internal var messageActions: MessageActions? = null
        private set

    private var callNotifier: CallNotifier? = null
    private var groupCallNotifier: GroupCallNotifier? = null

    /**
     * The first use starts the launch, before anything else touches the database (package A). Until its answer, and
     * unless that is [AppStart.Ready], the activity's `LaunchComponent` shows only one screen and the app never reads
     * [graph], [bluetooth] or [debugLinks], nor starts [meshService]. A later try may still open it.
     */
    val launcher: AppLauncher by lazy {
        startAndroidApp(
                context = this,
                bluetooth = { bluetooth },
                notifications = { androidNotificationAccess(this) },
                radioState = meshService.radioState,
                stopMeshService = meshService::stopForWipe,
                restartApp = ::restart,
                calls = CallsSwitch(BuildMode.CALLS),
            )
            // Here, not in the activity: the system may start the process with none (MeshRestartReceiver).
            .also { it.onOpened(closed = ::closed, action = ::opened) }
    }

    private fun opened(app: AppStart.Ready) {
        // A launch that finished an interrupted wipe stopped the service on the way; the new graph may run it again.
        meshService.launchReady()
        app.graph.followOpenFiles(meshService.radioState.inFront)
        messageActions =
            app.graph.notifyAboutMessages(
                messageNotifications,
                inFront = meshService.radioState.inFront,
                locked = phoneLocked(),
                texts = AppNotificationTexts,
            )
        callNotifier = app.graph.announceCalls(callNotifications, CallRingtone(this), meshService.radioState.inFront)
        groupCallNotifier =
            app.graph.announceGroupCalls(AndroidGroupCallNotifications(this), meshService.radioState.inFront)
        callService.follow()
    }

    /**
     * The database was found damaged: the screen that says so is all that is left of the app. The mesh service is
     * stopped already.
     */
    private fun closed() {
        messageActions?.end()
        messageActions = null
        callNotifier?.end()
        callNotifier = null
        groupCallNotifier?.end()
        groupCallNotifier = null
    }

    val start: AppStart
        get() = launcher.start.value

    /** Only over [AppStart.Ready]. */
    val graph: AppGraph by lazy { (start as AppStart.Ready).graph }
    internal val meshService = MeshServiceHost(this)
    internal val callService = CallServiceHost(this)
    val debugLinks: (String) -> Unit by lazy { BuildMode.debugLinks(graph) }

    /**
     * After an emergency wipe: a new process on C1. The old one holds the wiped identity and a mesh runtime cut off
     * from the radio in memory, so it ends here. MeshService was stopped at the start of the wipe; if the system still
     * restarts it (sticky), the new process finds no identity and the service stops at once.
     */
    private fun restart() {
        startActivity(Intent.makeRestartActivityTask(ComponentName(this, MainActivity::class.java)))
        Runtime.getRuntime().exit(0)
    }
}
