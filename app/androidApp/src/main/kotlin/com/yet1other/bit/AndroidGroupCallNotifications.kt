package com.yet1other.bit

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.root.link.AppLink
import com.yet1other.bit.notifications.call.GroupCallNotificationPresenter
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_notification_channel_groups
import com.yet1other.bit.resources.call_notification_group
import org.jetbrains.compose.resources.getString

/** One notification for each group with a call, in a channel without a sound. */
internal class AndroidGroupCallNotifications(private val context: Context) : GroupCallNotificationPresenter {
    private val manager = context.getSystemService(NotificationManager::class.java)

    override suspend fun show(chat: ChatId, group: String, host: String) {
        val channel = getString(Res.string.call_notification_channel_groups)
        val text = getString(Res.string.call_notification_group, host)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, channel, NotificationManager.IMPORTANCE_LOW),
        )
        manager.notify(
            tag(chat),
            NOTIFICATION_ID,
            Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_call)
                .setContentTitle(group)
                .setContentText(text)
                .setCategory(Notification.CATEGORY_SOCIAL)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setLocalOnly(true)
                .setAutoCancel(true)
                .setContentIntent(open(chat))
                .build(),
        )
    }

    override fun clear(chat: ChatId) = manager.cancel(tag(chat), NOTIFICATION_ID)

    override fun clearAll() {
        manager.activeNotifications.filter { it.id == NOTIFICATION_ID }.forEach { manager.cancel(it.tag, it.id) }
    }

    /** The link makes the intents of two chats different ones. */
    private fun open(chat: ChatId): PendingIntent {
        val intent =
            Intent(context, MainActivity::class.java)
                .setData(Uri.parse(AppLink.Chat(chat).url))
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun tag(chat: ChatId) = "$TAG${chat.value}"

    private companion object {
        const val CHANNEL_ID = "group-calls"
        const val TAG = "group-call/"

        /** 4 and 5: [AndroidCallNotifications] and [CallService]. */
        const val NOTIFICATION_ID = 6
    }
}
