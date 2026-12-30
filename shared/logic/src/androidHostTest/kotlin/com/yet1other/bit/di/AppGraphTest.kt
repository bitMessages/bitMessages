package com.yet1other.bit.di

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.yet1other.bit.audio.di.AndroidAudioBindings
import com.yet1other.bit.background.ScreenPresence
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.ChatDao
import com.yet1other.bit.database.driver.DatabaseDriverFactory
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.database.saved.SavedDao
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.HistoryPlace
import com.yet1other.bit.domain.device.AppPresence
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.device.NotificationAccess
import com.yet1other.bit.domain.device.NotificationPermission
import com.yet1other.bit.domain.identity.IdentityState
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.settings.model.AppVersion
import com.yet1other.bit.domain.storage.StorageRepository
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.feature.chat.di.AndroidChatBindings
import com.yet1other.bit.feature.root.main.RootComponent
import com.yet1other.bit.feature.tab.settings.AppLanguage
import com.yet1other.bit.feature.tab.settings.page.data.DataStorageComponent
import com.yet1other.bit.feature.tab.settings.page.network.BackgroundWork
import com.yet1other.bit.media.di.AndroidFileBindings
import com.yet1other.bit.media.di.AndroidMediaBindings
import com.yet1other.bit.media.di.MediaBindings
import com.yet1other.bit.media.file.FileDisk
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import com.yet1other.bit.vault.SecretStore
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.createGraphFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

/** A radio that never sees anything: enough to build the real graph on the JVM. */
internal object SilentRadio : BleRadio {
    override val events: Flow<RadioEvent> = emptyFlow()

    override fun startScan() = Unit

    override fun stopScan() = Unit

    override fun startAdvertising() = Unit

    override fun stopAdvertising() = Unit

    override fun connect(ref: RadioDeviceRef.Remote) = Unit

    override fun disconnect(ref: RadioDeviceRef) = Unit

    override suspend fun write(ref: RadioDeviceRef, segment: ByteArray) = WriteResult.Disconnected
}

/** The real graph with every module's contributions, over in-memory platform parts. */
@DependencyGraph(
    AppScope::class,
    excludes =
        [
            AndroidAudioBindings::class,
            AndroidChatBindings::class,
            AndroidMediaBindings::class,
            AndroidFileBindings::class,
            MediaBindings::class,
        ],
)
internal interface TestAppGraph : AppGraph, HostAudio, HostPhotos {
    /** To put content into the database, and the page over it, without a screen or a radio. */
    val chatDao: ChatDao
    val messageDao: MessageDao
    val savedDao: SavedDao
    val storageRepository: StorageRepository
    val savedMessages: SavedMessagesRepository
    val dataStorageFactory: DataStorageComponent.Factory

    @Provides fun presence(): AppPresence = ScreenPresence(MutableStateFlow(true))

    @Provides fun backgroundWork(): BackgroundWork = BackgroundWork(chosenByUser = true)

    @Provides
    fun appLanguage(): AppLanguage =
        object : AppLanguage {
            override val isChoosable = true

            override fun open() = Unit
        }

    @Provides
    fun databaseDriverFactory(): DatabaseDriverFactory = DatabaseDriverFactory {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { AppDatabase.Schema.synchronous().create(it) }
        DriverResult.Ok(OneAtATimeDriver(driver))
    }

    @Provides
    fun secrets(): SecretStore =
        object : SecretStore {
            private val values = HashMap<String, String>()

            override suspend fun get(key: String) = values[key]

            override suspend fun put(key: String, value: String) {
                values[key] = value
            }
        }

    @Provides
    fun bluetooth(): BluetoothAccess =
        object : BluetoothAccess {
            override val permission = MutableStateFlow(BluetoothPermission.Granted)

            override suspend fun request() = BluetoothPermission.Granted

            override fun openSettings() = Unit
        }

    @Provides
    fun notifications(): NotificationAccess =
        object : NotificationAccess {
            override val permission = MutableStateFlow(NotificationPermission.Granted)
            override val controlsLockScreenText = true

            override suspend fun request() = NotificationPermission.Granted

            override fun openSettings() = Unit
        }

    @Provides fun version(): AppVersion = AppVersion("test")

    @Provides fun fileDisk(): FileDisk = MemoryFileDisk()

    @Provides
    fun wipe(): WipeService =
        object : WipeService {
            override val state = MutableStateFlow<WipeState>(WipeState.Idle)

            override fun holdStarted() = Unit

            override fun holdReleased() = Unit

            override fun countdownStarted() = Unit

            override fun countdownCancelled() = Unit
        }

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(@Provides radio: BleRadio): TestAppGraph
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AppGraphTest {

    private val graph = createGraphFactory<TestAppGraph.Factory>().create(SilentRadio)

    @Test
    fun rootStartsOnOnboardingWithoutAnIdentity() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(StandardTestDispatcher())
        try {
            val root = graph.rootComponentFactory(DefaultComponentContext(LifecycleRegistry()), startLink = null)
            assertIs<RootComponent.Child.Waiting>(root.stack.value.active.instance)
        } finally {
            Dispatchers.resetMain()
            isAssertOnMainThreadEnabled = true
        }
    }

    @Test
    fun onboardingMakesTheIdentityAndAMessageWithoutASessionStaysQueued() = runTest {
        assertEquals(
            IdentityState.NeedsOnboarding,
            graph.identityRepository.state.filter { it != IdentityState.Loading }.first(),
        )
        val keys = graph.identityRepository.prepare()!!
        assertEquals(keys, graph.identityRepository.prepare(), "the keys are made once")
        assertEquals(true, graph.identityRepository.finish("Alex", avatar = null))
        val ready = graph.identityRepository.state.filter { it is IdentityState.Ready }.first() as IdentityState.Ready
        assertEquals("Alex", ready.identity.nickname)
        assertEquals(8, ready.identity.keys.fingerprint.split(" ").size)

        // A chat exists once a peer's session was Established; here the graph's messaging makes it directly.
        val chat = graph.messaging.chatWith(com.yet1other.bit.transport.PeerId(0x3F2A000000000001))

        graph.chatRepository.sendText(com.yet1other.bit.domain.chat.model.ChatId(chat), "  hello ")

        val message =
            graph.chatHistory
                .history(com.yet1other.bit.domain.chat.model.ChatId(chat), HistoryPlace.Newest)
                .window
                .first()
                .entries
                .single() as ChatMessage
        assertEquals("hello", message.text)
        assertEquals(com.yet1other.bit.domain.chat.model.DeliveryStatus.Queued, message.status)
        assertEquals("3F2A", graph.chatRepository.chats().first().single().peerCode)
    }
}
