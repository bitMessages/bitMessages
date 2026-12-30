package com.yet1other.bit.data.settings

import com.yet1other.bit.data.storage.shown
import com.yet1other.bit.data.storage.stored
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.domain.settings.NotificationSettingsRepository
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Two rows of the `setting` table. A missing or unknown value reads as the default: notify, without the text. */
@Inject
internal class DefaultNotificationSettingsRepository(
    private val settings: SettingDao,
) : NotificationSettingsRepository {

    override val messages: Flow<Boolean> = settings.value(MESSAGES).map { it != OFF }.shown(READ)

    override suspend fun setMessages(on: Boolean) = stored { settings.put(MESSAGES, if (on) ON else OFF) }

    override val textOnLockScreen: Flow<Boolean> = settings.value(TEXT_ON_LOCK_SCREEN).map { it == ON }.shown(READ)

    override suspend fun setTextOnLockScreen(on: Boolean) = stored {
        settings.put(TEXT_ON_LOCK_SCREEN, if (on) ON else OFF)
    }

    private companion object {
        const val READ = "read the notification settings"
        const val MESSAGES = "notify_messages"
        const val TEXT_ON_LOCK_SCREEN = "notify_text_on_lock_screen"
        const val ON = "on"
        const val OFF = "off"
    }
}
