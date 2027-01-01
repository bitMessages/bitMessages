package com.yet1other.bit

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.notifications.call.CallNotificationPresenter
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_accept
import com.yet1other.bit.resources.call_decline
import com.yet1other.bit.resources.call_notification_channel
import com.yet1other.bit.resources.call_notification_incoming
import org.jetbrains.compose.resources.getString

/**
 * The notification of a call that comes in, in the channel "Calls" with the ringtone of the phone. "Accept" and a tap
 * open the app, because Android gives the microphone only to an app that is in front; "Decline" works without it, on a
 * locked phone too.
 */
internal class AndroidCallNotifications(private val context: Context, private val randomBytes: () -> RandomBytes) :
    CallNotificationPresenter {
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** Of the "Accept" that is shown. Any app can start [MainActivity], and none of them may answer a call. */
    private var acceptToken: ByteArray? = null

    override suspend fun show(name: String) {
        val channel = getString(Res.string.call_notification_channel)
        val text = getString(Res.string.call_notification_incoming)
        val accept = getString(Res.string.call_accept)
        val decline = getString(Res.string.call_decline)
        createChannel(channel)
        val token = randomBytes().next(TOKEN_BYTES)
        acceptToken = token
        val notification =
            Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_call)
                .setContentTitle(name)
                .setContentText(text)
                .setCategory(Notification.CATEGORY_CALL)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setLocalOnly(true)
                .setOngoing(true)
                .setShowWhen(false)
                .setTimeoutAfter(CallLimits.RING_MS)
                .setContentIntent(openApp(context))
                .addAction(
                    Notification.Action.Builder(null, decline, CallActionReceiver.hangUp(context)).build(),
                )
                .addAction(Notification.Action.Builder(null, accept, acceptIntent(token)).build())
                .build()
        notification.flags = notification.flags or Notification.FLAG_INSISTENT
        manager.notify(NOTIFICATION_ID, notification)
    }

    override fun clear() {
        acceptToken = null
        manager.cancel(NOTIFICATION_ID)
    }

    /**
     * Did "Accept" of the notification that is shown now make [intent]. Once: the same intent answers no other call.
     */
    fun isAccept(intent: Intent): Boolean {
        val token = acceptToken ?: return false
        if (intent.action != ACTION_ACCEPT || !token.contentEquals(intent.getByteArrayExtra(TOKEN))) return false
        acceptToken = null
        return true
    }

    private fun createChannel(name: String) {
        val ringtone =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, name, NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), ringtone)
                enableVibration(true)
            },
        )
    }

    private fun acceptIntent(token: ByteArray): PendingIntent {
        val intent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_ACCEPT)
                .putExtra(TOKEN, token)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(context, NOTIFICATION_ID, intent, flags)
    }

    companion object {
        const val ACTION_ACCEPT = "com.yet1other.bit.action.ACCEPT_CALL"
        private const val TOKEN = "token"
        private const val TOKEN_BYTES = 16
        private const val CHANNEL_ID = "calls"

        /** 1 to 3: the mesh and the messages. */
        private const val NOTIFICATION_ID = 4

        /** The launcher's intent: brings the running task back, where the call is over everything. */
        fun openApp(context: Context): PendingIntent {
            val open =
                Intent(context, MainActivity::class.java)
                    .setAction(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
