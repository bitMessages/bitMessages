package com.yet1other.bit.feature.tab.settings

import com.yet1other.bit.domain.device.NotificationAccess
import com.yet1other.bit.domain.device.NotificationPermission
import com.yet1other.bit.domain.settings.NotificationSettingsRepository
import com.yet1other.bit.domain.storage.NotStoredException
import kotlinx.coroutines.flow.MutableStateFlow

internal class FakeNotificationSettings : NotificationSettingsRepository {
    /** No room left on the phone: every write throws. */
    var full = false

    override val messages = MutableStateFlow(true)

    override suspend fun setMessages(on: Boolean) {
        if (full) throw NotStoredException(IllegalStateException())
        messages.value = on
    }

    override val textOnLockScreen = MutableStateFlow(false)

    override suspend fun setTextOnLockScreen(on: Boolean) {
        if (full) throw NotStoredException(IllegalStateException())
        textOnLockScreen.value = on
    }
}

/** [answer]: what the user picks in the system prompt; null: the system shows none and nothing changes. */
internal class FakeNotificationAccess(
    initial: NotificationPermission = NotificationPermission.Granted,
    private val answer: NotificationPermission? = null,
) : NotificationAccess {
    override val permission = MutableStateFlow(initial)
    override val controlsLockScreenText = true

    var requests = 0
        private set

    var settingsOpened = 0
        private set

    override suspend fun request(): NotificationPermission {
        requests++
        if (answer != null) permission.value = answer
        return permission.value
    }

    override fun openSettings() {
        settingsOpened++
    }
}
