package com.yet1other.bit.database.identity

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.foreignKeysOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IdentityDaoTest {
    private val database = AppDatabase(
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also { AppDatabase.Schema.synchronous().create(it) },
    )

    @Test
    fun theAvatarIsStoredBesideTheNicknameOnceThereIsAnIdentity() = runTest {
        val dao = DefaultIdentityDao(database, AppDispatchers(io = StandardTestDispatcher(testScheduler)))
        assertFalse(dao.setAvatarSeed(0x100501), "before onboarding ended")
        assertNull(dao.own().first())

        dao.create("Kim", nowMs = 1)
        assertEquals(OwnProfile("Kim", avatarSeed = null), dao.own().first(), "nothing chosen")

        assertTrue(dao.setAvatarSeed(0x100501))
        dao.setNickname("Kim 2")
        assertEquals(OwnProfile("Kim 2", 0x100501), dao.own().first())
    }
}
