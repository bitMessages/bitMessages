package com.yet1other.bit.database.identity

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.cash.turbine.test
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.foreignKeysOn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest

class IdentityDaoTest {
    private val database =
        AppDatabase(
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
                AppDatabase.Schema.synchronous().create(it)
            },
        )

    @Test
    fun theAvatarIsStoredBesideTheNicknameOnceThereIsAnIdentity() = runTest {
        val dao = DefaultIdentityDao(database, AppDispatchers(io = StandardTestDispatcher(testScheduler)))
        assertFalse(dao.setAvatarSeed(0x100501), "before onboarding ended")
        assertNull(dao.own().first())

        dao.create("Kim", avatarSeed = null, nowMs = 1)
        assertEquals(OwnProfile("Kim", avatarSeed = null), dao.own().first(), "nothing chosen")

        assertTrue(dao.setAvatarSeed(0x100501))
        dao.setNickname("Kim 2")
        assertEquals(OwnProfile("Kim 2", 0x100501), dao.own().first())
    }

    /** Stored, it would stop every later announce. */
    @Test
    fun aSeedThatIsNotThreeBytesIsRefused() = runTest {
        val dao = DefaultIdentityDao(database, AppDispatchers(io = StandardTestDispatcher(testScheduler)))
        dao.create("Kim", avatarSeed = null, nowMs = 1)
        for (seed in listOf(0x1000000, -1)) assertFailsWith<IllegalArgumentException>("$seed") {
            dao.setAvatarSeed(seed)
        }
        assertNull(dao.own().first()?.avatarSeed)

        for (seed in listOf(0xFFFFFF, 0)) {
            assertTrue(dao.setAvatarSeed(seed))
            assertEquals(seed, dao.own().first()?.avatarSeed)
        }
    }

    @Test
    fun theFirstRowHasTheChosenAvatarWithTheNickname() = runTest {
        val dao = DefaultIdentityDao(database, AppDispatchers(io = StandardTestDispatcher(testScheduler)))
        for (seed in listOf(0x1000000, -1)) assertFailsWith<IllegalArgumentException>("$seed") {
            dao.create("Kim", seed, nowMs = 1)
        }
        assertNull(dao.own().first())

        dao.own().test {
            assertNull(awaitItem())
            dao.create("Kim", 0x100501, nowMs = 1)
            assertEquals(OwnProfile("Kim", 0x100501), awaitItem())
        }
    }
}
