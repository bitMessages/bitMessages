package com.yet1other.bit.data.settings

import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.domain.settings.AppVersion
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Read receipts off: a chat read while they were on does not tell the peer later. */
class SettingsRepositoryTest {
    private val values = MutableStateFlow(emptyMap<String, String>())
    private val settingDao = object : SettingDao {
        override fun value(key: String): Flow<String?> = values.map { it[key] }
        override suspend fun put(key: String, value: String) {
            values.value += key to value
        }
    }
    private val messageCalls = mutableListOf<String>()
    private val messageDao = Proxy.newProxyInstance(MessageDao::class.java.classLoader, arrayOf(MessageDao::class.java)) { _, method, _ ->
        messageCalls += method.name
        Unit
    } as MessageDao

    private val repository = DefaultSettingsRepository(settingDao, messageDao, AppVersion("1.0"))

    @Test
    fun readReceiptsOffDropsTheOwedReadMarks() = runTest {
        assertTrue(repository.readReceipts.first())

        repository.setReadReceipts(false)
        assertFalse(repository.readReceipts.first())
        assertEquals(listOf("dropOwedReadMarks"), messageCalls)

        repository.setReadReceipts(true)
        assertTrue(repository.readReceipts.first())
        assertEquals(listOf("dropOwedReadMarks"), messageCalls, "turning them on owes nothing new")
    }
}
