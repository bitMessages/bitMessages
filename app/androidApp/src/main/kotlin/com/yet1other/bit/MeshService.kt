package com.yet1other.bit

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.service_mesh_channel
import com.yet1other.bit.resources.service_mesh_title
import com.yet1other.bit.resources.service_mesh_turn_off
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

/**
 * Keeps the process running in the background while the mesh is on (architecture §7.3), with an ongoing notification.
 * It owns neither the mesh nor the graph; [MeshServiceHost] decides when it runs. Sticky: after a kill the system
 * starts it again with no intent; then, and after [ACTION_SYSTEM_START], it stays only if the mesh can run (see
 * [MeshServiceHost.onStartCommand]). The notification says only that the mesh is on: no names, messages, peers or
 * counts. "Turn off in background" is its one action. While a start by the system is being decided it has the neutral
 * title of the channel and no action. Without POST_NOTIFICATIONS the service runs and the system hides the
 * notification.
 */
internal class MeshService : Service() {
    private val host
        get() = (application as BitMessageApplication).meshService

    private val scope = MainScope()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForeground has a time limit of seconds, and this only reads a few strings of the app's own assets first.
        scope.launch {
            val texts = texts()
            val bySystem = intent == null || intent.action == ACTION_SYSTEM_START
            host.onStartCommand(this@MeshService, startId, bySystem) {
                startForeground(
                    NOTIFICATION_ID,
                    notification(texts),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
                )
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        host.onDestroy(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** With or without the action, after the setting changed. */
    fun showAgain() {
        scope.launch {
            val texts = texts()
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(texts))
        }
    }

    private class Texts(val channel: String, val title: String, val turnOff: String)

    private suspend fun texts() =
        Texts(
            channel = getString(Res.string.service_mesh_channel),
            title = getString(Res.string.service_mesh_title),
            turnOff = getString(Res.string.service_mesh_turn_off),
        )

    private fun notification(texts: Texts): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(CHANNEL_ID, texts.channel, NotificationManager.IMPORTANCE_LOW),
            )
        // The launcher's intent: brings the running task back instead of a second activity.
        val open =
            Intent(this, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_mesh)
            .setContentTitle(if (host.meshClaimed) texts.title else texts.channel)
            .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setShowWhen(false)
            .apply { if (host.meshClaimed && host.canTurnOffInBackground) addAction(turnOffAction(texts.turnOff)) }
            .build()
    }

    /** Works on a locked phone: it only makes this phone quieter. */
    private fun turnOffAction(label: String): Notification.Action {
        val tap =
            PendingIntent.getBroadcast(
                this,
                0,
                Intent(this, MeshBackgroundReceiver::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            )
        return Notification.Action.Builder(null, label, tap).build()
    }

    companion object {
        /** The start [MeshServiceHost.startFromSystem] asks for, not yet decided. */
        const val ACTION_SYSTEM_START = "com.yet1other.bit.action.SYSTEM_START"

        private const val CHANNEL_ID = "mesh"
        private const val NOTIFICATION_ID = 1
    }
}
