package com.yet1other.bit.data.identity

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.readLongAt
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.crypto.DefaultAvatar
import com.yet1other.bit.data.live.LiveRecording
import com.yet1other.bit.data.settings.FakeSettingsRepository
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.identity.MyIdentity
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.AvatarSeed
import com.yet1other.bit.messaging.MeshRuntime
import com.yet1other.bit.messaging.RuntimeMode
import com.yet1other.bit.testing.MemorySecretStore
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.vault.DefaultKeyVault
import com.yet1other.bit.vault.IdentityKeys
import com.yet1other.bit.vault.KeyVaultResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Your own nickname and avatar, over a real database, on the JVM and on iOS. */
class DefaultIdentityRepositoryTest {
    private val vault = DefaultKeyVault(MemorySecretStore())
    private val database = AppDatabase((inMemoryDatabaseDriverFactory().create(null) as DriverResult.Ok).driver)
    private val io = Dispatchers.Default.limitedParallelism(1)
    private val daos = DatabaseDaos.create(database, AppDispatchers(default = io, io = io, unconfined = io))

    /** Another one over the same vault and database is a restart. */
    private fun repository() = DefaultIdentityRepository(
        vault,
        daos.identities,
        object : MeshRuntime {
            override val mode = MutableStateFlow(RuntimeMode.Stopped)
            override fun start() = Unit
        },
        object : LiveRecording {
            override fun start() = Unit
        },
        object : BluetoothAccess {
            override val permission = MutableStateFlow(BluetoothPermission.Denied)
            override suspend fun request() = BluetoothPermission.Denied
            override fun openSettings() = Unit
        },
        FakeSettingsRepository(meshOn = false),
        WallClock { 1_000 },
    )

    private suspend fun DefaultIdentityRepository.await(what: String, matches: (MyIdentity) -> Boolean): MyIdentity =
        withContext(Dispatchers.Default) {
            checkNotNull(
                runCatching {
                    withTimeout(10_000) { state.filterIsInstance<IdentityState.Ready>().first { matches(it.identity) }.identity }
                }.getOrNull(),
            ) { "timed out: $what, at ${state.value::class.simpleName}" }
        }

    @Test
    fun theDefaultOfTheKeyUntilYouChooseAndTheChoiceSurvivesARestart() = runTest {
        val repository = repository()
        assertTrue(repository.finish("Kim"))
        val keys = assertIs<KeyVaultResult.Present<IdentityKeys>>(vault.identity()).value
        val default = AvatarSeed(DefaultAvatar.seed(keys.peerId.readLongAt(0))).avatarOrNull(null)
        assertEquals(default, repository.await("onboarded") { true }.avatar)

        assertTrue(repository.setAvatar(Avatar.Emoji(index = 5, color = 1)))
        assertEquals("Kim", repository.await("the choice") { it.avatar == Avatar.Emoji(5, 1) }.nickname)
        assertTrue(repository.rename("Lee"))
        assertEquals(Avatar.Emoji(5, 1), repository.await("the new nickname") { it.nickname == "Lee" }.avatar)

        assertEquals(Avatar.Emoji(5, 1), repository().await("the restart") { true }.avatar)
    }

    /** Others see your code and no name, so they draw the default instead of a letter; you see the same. */
    @Test
    fun aLetterNeedsANameOthersCanSee() = runTest {
        vault.createIdentity()
        daos.identities.create("#3F2A", nowMs = 1)
        daos.identities.setAvatarSeed(0x200012)
        assertIs<Avatar.Shape>(repository().await("the stored name") { true }.avatar)

        daos.identities.setNickname("Kim")
        assertEquals(Avatar.Letter(18), repository().await("a name") { it.nickname == "Kim" }.avatar)
    }

    @Test
    fun beforeOnboardingEndedThereIsNothingToChange() = runTest {
        val repository = repository()
        assertFalse(repository.setAvatar(Avatar.Shape(1, 1)))

        repository.finish("Kim")
        assertEquals(null, daos.identities.own().first()?.avatarSeed, "the early choice left nothing")
    }

    @Test
    fun anAvatarOutsideTheTablesIsNotStored() = runTest {
        val repository = repository()
        repository.finish("Kim")
        assertFailsWith<IllegalArgumentException> { repository.setAvatar(Avatar.Shape(Avatar.SHAPES, 0)) }
        assertEquals(null, daos.identities.own().first()?.avatarSeed)
    }

    /** ADR-055 §2: an older build stored such names. Only what is announced is repaired; the owner edits the rest. */
    @Test
    fun aStoredNicknameThatIsNoLongerAllowedStaysUntilItsOwnerChangesIt() = runTest {
        vault.createIdentity()
        daos.identities.create("C#", nowMs = 1)
        val repository = repository()
        assertEquals("C#", repository.await("the stored name") { true }.nickname)

        assertFalse(repository.rename("C# 2"))
        assertEquals("C#", daos.identities.own().first()?.nickname, "a refused name changes nothing")
        assertTrue(repository.rename("C"))
        assertEquals("C", repository.await("the new name") { it.nickname == "C" }.nickname)
    }

    @Test
    fun onboardingRefusesANumberSign() = runTest {
        val repository = repository()
        assertFalse(repository.finish("Kim #3F2A"))
        assertFalse(daos.identities.exists())
        assertTrue(repository.finish("Kim"))
    }
}
