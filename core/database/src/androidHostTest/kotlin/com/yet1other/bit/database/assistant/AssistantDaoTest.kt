package com.yet1other.bit.database.assistant

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AssistantDaoTest {

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also {
        AppDatabase.Schema.synchronous().create(it)
    }
    private val database = AppDatabase(driver)

    private fun TestScope.dao() = DefaultAssistantDao(database, AppDispatchers(io = StandardTestDispatcher(testScheduler)))

    @Test
    fun linesComeBackOldestFirstWithTheirFields() = runTest {
        val dao = dao()

        val question = dao.insert(true, "What is 2+2?", null, null, null, newChat = false, createdAtMs = 10)
        val reply = dao.insert(false, "4", "GEMINI_NANO", "MakeShorter", "STOPPED", newChat = false, createdAtMs = 10)

        val rows = dao.messages().first()
        assertEquals(listOf(question, reply), rows.map { it.id })
        assertTrue(rows[0].mine)
        assertEquals(AssistantRow(reply, false, "4", "GEMINI_NANO", "MakeShorter", "STOPPED", false, 10), rows[1])
        assertEquals(rows[1], dao.message(reply))
    }

    @Test
    fun clearRemovesEveryLine() = runTest {
        val dao = dao()
        dao.insert(true, "a", null, null, null, newChat = false, createdAtMs = 1)
        val line = dao.insert(false, "", null, null, null, newChat = true, createdAtMs = 2)

        dao.clear()

        assertEquals(emptyList(), dao.messages().first())
        assertNull(dao.message(line))
    }
}
