package com.yet1other.bit

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Person
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.yet1other.bit.CallServiceHost.Companion.isHeld
import com.yet1other.bit.common.state.SystemClocks
import com.yet1other.bit.domain.call.Call
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.notifications.notificationName
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_end_label
import com.yet1other.bit.resources.call_mute
import com.yet1other.bit.resources.call_notification_channel_ongoing
import com.yet1other.bit.resources.call_notification_ongoing
import com.yet1other.bit.resources.call_unmute
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

/**
 * Keeps the microphone and the process for a call while the app is not in front, with a notification that says who it
 * is with, how long it lasts, and has "Mute" and "End". It owns nothing of the call; [CallServiceHost] decides when it
 * runs. Not sticky: no call is older than the process.
 */
internal class CallService : Service() {
    private val app
        get() = application as BitMessageApplication

    private val scope = MainScope()
    private var following: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        scope.launch {
            val texts = texts()
            val call = app.graph.callRepository.call.first()
            val name = call?.let { name(it) }.orEmpty()
            app.callService.onStartCommand(this@CallService, startId) {
                startForeground(
                    NOTIFICATION_ID,
                    notification(texts, name, call),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                )
            }
            following?.cancel()
            following = scope.launch { follow() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        app.callService.onDestroy(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private suspend fun follow() {
        val manager = getSystemService(NotificationManager::class.java)
        app.graph.callRepository.call.collect { call ->
            if (call?.isHeld == true) manager.notify(NOTIFICATION_ID, notification(texts(), name(call), call))
        }
    }

    private suspend fun name(call: Call) = notificationName(app.graph.peerRepository.peer(call.peer).first().name)

    private class Texts(
        val channel: String,
        val text: String,
        val mute: String,
        val unmute: String,
        val end: String,
    )

    private suspend fun texts() =
        Texts(
            channel = getString(Res.string.call_notification_channel_ongoing),
            text = getString(Res.string.call_notification_ongoing),
            mute = getString(Res.string.call_mute),
            unmute = getString(Res.string.call_unmute),
            end = getString(Res.string.call_end_label),
        )

    private fun notification(texts: Texts, name: String, call: Call?): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(CHANNEL_ID, texts.channel, NotificationManager.IMPORTANCE_LOW),
            )
        val title = name.ifEmpty { texts.channel }
        val muted = call?.muted == true
        val mute =
            Notification.Action.Builder(
                    null,
                    if (muted) texts.unmute else texts.mute,
                    CallActionReceiver.mute(this, on = !muted),
                )
                .build()
        val builder =
            Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_call)
                .setContentTitle(title)
                .setContentText(texts.text)
                .setCategory(Notification.CATEGORY_CALL)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(AndroidCallNotifications.openApp(this))
                .setLocalOnly(true)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .addAction(mute)
        (call?.stage as? CallStage.Talking)?.let {
            builder
                .setWhen(System.currentTimeMillis() - (SystemClocks.monotonic.nowMs() - it.sinceMs))
                .setShowWhen(true)
                .setUsesChronometer(true)
        }
        val hangUp = CallActionReceiver.hangUp(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setStyle(Notification.CallStyle.forOngoingCall(Person.Builder().setName(title).build(), hangUp))
        } else {
            builder.addAction(Notification.Action.Builder(null, texts.end, hangUp).build())
        }
        return builder.build()
    }

    private companion object {
        const val CHANNEL_ID = "call"
        const val NOTIFICATION_ID = 5
    }
}
