package com.yet1other.bit.data.settings

import com.yet1other.bit.database.setting.SettingDao
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest

class NotificationSettingsRepositoryTest {
    private val values = MutableStateFlow(emptyMap<String, String>())
    private val settingDao =
        object : SettingDao {
            override fun value(key: String): Flow<String?> = values.map { it[key] }

            override suspend fun put(key: String, value: String) {
                values.value += key to value
            }
        }

    private fun repository() = DefaultNotificationSettingsRepository(settingDao)

    @Test
    fun withoutAChoiceMessagesNotifyAndTheLockScreenHidesTheirText() = runTest {
        assertTrue(repository().messages.first())
        assertFalse(repository().textOnLockScreen.first())
    }

    @Test
    fun theChoicesAreReadBackAfterARestart() = runTest {
        repository().setMessages(false)
        repository().setTextOnLockScreen(true)

        assertFalse(repository().messages.first())
        assertTrue(repository().textOnLockScreen.first())

        repository().setMessages(true)
        repository().setTextOnLockScreen(false)

        assertTrue(repository().messages.first())
        assertFalse(repository().textOnLockScreen.first())
    }

    @Test
    fun aValueFromANewerVersionNeverShowsTheText() = runTest {
        settingDao.put("notify_text_on_lock_screen", "only_names")

        assertFalse(repository().textOnLockScreen.first())
    }
}
