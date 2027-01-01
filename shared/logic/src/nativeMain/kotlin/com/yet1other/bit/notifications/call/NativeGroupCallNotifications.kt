package com.yet1other.bit.notifications.call

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.root.link.AppLink
import com.yet1other.bit.notifications.NativeMessageNotifications
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNUserNotificationCenter

/** One notification for each group with a call, without a sound. [text]: what stands under its name, for a host. */
class NativeGroupCallNotifications(private val text: suspend (host: String) -> String) :
    GroupCallNotificationPresenter {
    private val center = UNUserNotificationCenter.currentNotificationCenter()

    override suspend fun show(chat: ChatId, group: String, host: String) {
        val body = text(host)
        val content =
            UNMutableNotificationContent().apply {
                setTitle(group)
                setBody(body)
                setThreadIdentifier(chat.identifier)
                setUserInfo(mapOf<Any?, Any?>(NativeMessageNotifications.LINK to AppLink.Chat(chat).url))
            }
        center.addNotificationRequest(
            UNNotificationRequest.requestWithIdentifier(chat.identifier, content, trigger = null),
            withCompletionHandler = null,
        )
    }

    override fun clear(chat: ChatId) = clear(listOf(chat.identifier))

    override fun clearAll() {
        center.getDeliveredNotificationsWithCompletionHandler { delivered ->
            clear(
                delivered
                    .orEmpty()
                    .mapNotNull { (it as? UNNotification)?.request?.identifier }
                    .filter { it.startsWith(PREFIX) },
            )
        }
    }

    private fun clear(identifiers: List<String>) {
        center.removePendingNotificationRequestsWithIdentifiers(identifiers)
        center.removeDeliveredNotificationsWithIdentifiers(identifiers)
    }

    private val ChatId.identifier
        get() = "$PREFIX$value"

    private companion object {
        const val PREFIX = "group-call/"
    }
}
