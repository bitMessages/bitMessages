package com.yet1other.bit.notifications

import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.root.link.AppLink
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationCategory
import platform.UserNotifications.UNNotificationCategoryOptionHiddenPreviewsShowTitle
import platform.UserNotifications.UNNotificationInterruptionLevel
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import kotlin.coroutines.resume

/**
 * One notification per chat in Notification Center (ADR-058). While previews are hidden the system shows the name and
 * [MessageNotification.label] instead of the text. The app's notification delegate (Swift) gets a tap and gives
 * [LINK] of its `userInfo` to `AppRoot.openLink`. Without the permission the system drops it.
 */
class NativeMessageNotifications : MessageNotificationPresenter {
    private val center = UNUserNotificationCenter.currentNotificationCenter()
    private var registeredLabel: String? = null

    override fun show(notification: MessageNotification) {
        register(notification.label)
        val content = UNMutableNotificationContent().apply {
            setTitle(notification.name)
            setBody(notification.text ?: notification.label)
            setCategoryIdentifier(CATEGORY)
            setThreadIdentifier(notification.chat.identifier)
            setUserInfo(mapOf<Any?, Any?>(LINK to AppLink.Chat(notification.chat).url))
            if (notification.alert) {
                setSound(UNNotificationSound.defaultSound)
            } else {
                // A redraw of one that is there: into the list, with no sound and no banner.
                setInterruptionLevel(UNNotificationInterruptionLevel.UNNotificationInterruptionLevelPassive)
            }
        }
        // The same identifier replaces the notification of this chat.
        center.addNotificationRequest(
            UNNotificationRequest.requestWithIdentifier(notification.chat.identifier, content, trigger = null),
            withCompletionHandler = null,
        )
    }

    override fun clear(chat: ChatId) {
        center.removePendingNotificationRequestsWithIdentifiers(listOf(chat.identifier))
        center.removeDeliveredNotificationsWithIdentifiers(listOf(chat.identifier))
    }

    override suspend fun shown(): Set<ChatId> = suspendCancellableCoroutine { continuation ->
        center.getDeliveredNotificationsWithCompletionHandler { delivered ->
            continuation.resume(
                delivered.orEmpty().mapNotNullTo(HashSet()) { (it as? UNNotification)?.request?.identifier?.chat() },
            )
        }
    }

    /** The category holds what replaces a hidden text; again when the language changed. */
    private fun register(label: String) {
        if (label == registeredLabel) return
        registeredLabel = label
        val category = UNNotificationCategory.categoryWithIdentifier(
            identifier = CATEGORY,
            actions = emptyList<Any?>(),
            intentIdentifiers = emptyList<Any?>(),
            hiddenPreviewsBodyPlaceholder = label,
            options = UNNotificationCategoryOptionHiddenPreviewsShowTitle,
        )
        center.setNotificationCategories(setOf(category))
    }

    private val ChatId.identifier get() = "$PREFIX$value"

    private fun String.chat(): ChatId? = takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.toLongOrNull()?.let(::ChatId)

    private companion object {
        /** Also in `AppDelegate` (iOSApp.swift). */
        const val LINK = "link"
        const val CATEGORY = "message"
        const val PREFIX = "chat/"
    }
}
