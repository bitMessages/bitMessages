package com.yet1other.bit.wipe

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.di.AppGraph
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.settings.AppVersion
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.domain.settings.ThemeMode
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import com.yet1other.bit.vault.DefaultKeyVault
import com.yet1other.bit.vault.KeyVaultResult
import com.yet1other.bit.vault.SecretStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.createGraphFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs

/**
 * The emergency wipe end to end on the host: a real graph over a database file and a secret store, an identity and a
 * changed setting, then the app's wipe steps, then a new graph over the same file path and store, as iOS builds after
 * a wipe and Android after its restart. Nothing of the first identity may be left, and the first graph, still in
 * memory as on iOS, cannot reach the new database file (review of PR 13, finding 1).
 */
class WipeStepsTest {

    private val dir: File = Files.createTempDirectory("wipe-app").toFile()
    private val database = File(dir, "app.db")
    private val secrets = MapSecretStore()
    private val databases = DatabaseSwitch()
    private val keep = SavedKeep(secrets, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun after_the_wipe_the_database_the_settings_and_the_identity_entry_are_gone() = runTest {
        val before = graph()
        before.identityRepository.state.first { it != IdentityState.Loading }
        before.identityRepository.prepare()
        assertEquals(true, before.identityRepository.finish("Ruslan"))
        before.identityRepository.state.filter { it is IdentityState.Ready }.first()
        before.settingsRepository.setTheme(ThemeMode.Dark)
        assertIs<KeyVaultResult.Present<*>>(DefaultKeyVault(secrets).identity())

        // A wipe that a kill interrupted after the marker: the launch resume runs every step (a hold runs the same).
        val wipe = DefaultWipeService(MemoryMarker().also { it.write() }, steps(), backgroundScope) {}
        assertEquals(true, wipe.resumeIfMarked())
        assertEquals(WipeState.Idle, wipe.state.value)

        listOf("", "-wal", "-shm", "-journal").forEach { assertFalse(File(database.path + it).exists(), "app.db$it") }
        // The vault's own reader sees no identity: the entry name here and in DefaultKeyVault still match.
        assertEquals(KeyVaultResult.Absent, DefaultKeyVault(secrets).identity())

        databases.next()
        val after = graph()
        assertEquals(IdentityState.NeedsOnboarding, after.identityRepository.state.first { it != IdentityState.Loading })
        assertEquals(ThemeMode.System, after.settingsRepository.theme.first())

        // The old graph writes again, as its runtime or a repository scope could after the reset: it is cut off.
        assertFailsWith<CancellationException> { before.settingsRepository.setTheme(ThemeMode.Light) }
        assertEquals(ThemeMode.System, after.settingsRepository.theme.first())
    }

    @Test
    fun with_the_switch_off_saved_messages_come_back_after_the_wipe_and_the_switch_stays_off() = runTest {
        val before = graph()
        keep.attach(before.savedMessages, before.chatRepository)
        assertEquals(true, before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null), SavedItem("Meet at the tent", from = "3F2A"))))
        before.savedMessages.setEraseOnWipe(false)

        val wipe = DefaultWipeService(MemoryMarker().also { it.write() }, steps(), backgroundScope) {}
        // In real time: the copy's time limit must not run on the test's virtual clock while the database answers.
        assertEquals(true, withContext(Dispatchers.Default) { wipe.resumeIfMarked() })
        listOf("", "-wal", "-shm", "-journal").forEach { assertFalse(File(database.path + it).exists(), "app.db$it") }

        databases.next()
        val after = graph()
        keep.attach(after.savedMessages, after.chatRepository)
        val restored = after.chatRepository.messages(after.savedMessages.chat()).first { it.size == 2 }
        assertEquals(listOf("Gate code 4417", "Meet at the tent"), restored.map { it.text })
        assertEquals(listOf(null, "3F2A"), restored.map { it.forwardedFrom })
        assertEquals(false, after.savedMessages.eraseOnWipe.first { !it })
        // The copy is put back once: the entry is emptied last.
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (secrets.get(SavedKeep.ENTRY) != "") delay(10) } }
    }

    @Test
    fun with_the_switch_on_nothing_of_saved_messages_is_kept() = runTest {
        val before = graph()
        keep.attach(before.savedMessages, before.chatRepository)
        assertEquals(true, before.savedMessages.save(listOf(SavedItem("Gate code 4417", from = null))))

        val wipe = DefaultWipeService(MemoryMarker().also { it.write() }, steps(), backgroundScope) {}
        // In real time: the copy's time limit must not run on the test's virtual clock while the database answers.
        assertEquals(true, withContext(Dispatchers.Default) { wipe.resumeIfMarked() })

        assertEquals("", secrets.get(SavedKeep.ENTRY))
        databases.next()
        val after = graph()
        keep.attach(after.savedMessages, after.chatRepository)
        assertEquals(emptyList(), after.chatRepository.messages(after.savedMessages.chat()).first().map { it.text })
        assertEquals(true, after.savedMessages.eraseOnWipe.first())
    }

    @Test
    fun the_kept_entry_round_trips_any_text() {
        val items = listOf(SavedItem("line one\nline two\ttab", from = null), SavedItem("Привет 👋", from = "-"))
        assertEquals(items, SavedKeep.decode(SavedKeep.encode(items)))
        assertEquals(emptyList(), SavedKeep.decode(SavedKeep.encode(emptyList())))
        assertEquals(null, SavedKeep.decode("something else"))
    }

    private fun steps() = AppWipeSteps(
        secrets,
        RadioSwitch({ QuietRadio }, CoroutineScope(SupervisorJob() + Dispatchers.Default)),
        databases,
        keep,
        object : PlatformWipe {
            override fun stopService() = Unit
            // The same files as deleteAndroidDatabase, which needs an Android Context (core:database tests it).
            override fun deleteDatabase() {
                listOf("", "-wal", "-shm", "-journal").forEach { File(database.path + it).delete() }
            }
            override fun deleteFiles() = Unit
            override fun clearSystemTraces() = Unit
        },
    )

    private fun graph(): WipeTestGraph = createGraphFactory<WipeTestGraph.Factory>().create(
        databases.current(
            DatabaseDriverFactory {
                DriverResult.Ok(JdbcSqliteDriver("jdbc:sqlite:${database.path}", Properties(), AppDatabase.Schema.synchronous()))
            },
        ),
        secrets,
    )
}

@DependencyGraph(AppScope::class)
internal interface WipeTestGraph : AppGraph {
    val settingsRepository: SettingsRepository

    @Provides
    fun radio(): BleRadio = QuietRadio

    @Provides
    fun bluetooth(): BluetoothAccess = object : BluetoothAccess {
        override val permission = MutableStateFlow(BluetoothPermission.Denied)
        override suspend fun request() = BluetoothPermission.Denied
        override fun openSettings() = Unit
    }

    @Provides
    fun version(): AppVersion = AppVersion("test")

    @Provides
    fun wipe(): WipeService = object : WipeService {
        override val state = MutableStateFlow<WipeState>(WipeState.Idle)
        override fun holdStarted() = Unit
        override fun holdReleased() = Unit
    }

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(@Provides database: DatabaseDriverFactory, @Provides secrets: SecretStore): WipeTestGraph
    }
}

private class MapSecretStore : SecretStore {
    private val values = ConcurrentHashMap<String, String>()
    override suspend fun get(key: String) = values[key]
    override suspend fun put(key: String, value: String) {
        values[key] = value
    }
}

private class MemoryMarker : WipeMarker {
    private var present = false
    override fun exists() = present
    override fun write() {
        present = true
    }
    override fun delete() {
        present = false
    }
}

private object QuietRadio : BleRadio {
    override val events: Flow<RadioEvent> = emptyFlow()
    override fun startScan() = Unit
    override fun stopScan() = Unit
    override fun startAdvertising() = Unit
    override fun stopAdvertising() = Unit
    override fun connect(ref: RadioDeviceRef.Remote) = Unit
    override fun disconnect(ref: RadioDeviceRef) = Unit
    override suspend fun write(ref: RadioDeviceRef, segment: ByteArray) = WriteResult.Disconnected
}
