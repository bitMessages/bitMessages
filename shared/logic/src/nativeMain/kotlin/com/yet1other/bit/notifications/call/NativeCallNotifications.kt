package com.yet1other.bit.notifications.call

import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter

/**
 * One notification while somebody calls. It has no buttons: iOS gives the microphone only to an app that is in front,
 * so a tap opens the app, where the page of the call asks. [text]: what stands under the name.
 */
class NativeCallNotifications(private val text: suspend () -> String) : CallNotificationPresenter {
    private val center = UNUserNotificationCenter.currentNotificationCenter()

    override suspend fun show(name: String) {
        val body = text()
        val content =
            UNMutableNotificationContent().apply {
                setTitle(name)
                setBody(body)
                setSound(UNNotificationSound.defaultSound)
            }
        center.addNotificationRequest(
            UNNotificationRequest.requestWithIdentifier(IDENTIFIER, content, trigger = null),
            withCompletionHandler = null,
        )
    }

    override fun clear() {
        center.removePendingNotificationRequestsWithIdentifiers(listOf(IDENTIFIER))
        center.removeDeliveredNotificationsWithIdentifiers(listOf(IDENTIFIER))
    }

    private companion object {
        const val IDENTIFIER = "call"
    }
}
