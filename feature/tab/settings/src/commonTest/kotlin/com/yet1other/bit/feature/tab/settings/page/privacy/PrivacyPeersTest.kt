package com.yet1other.bit.feature.tab.settings.page.privacy

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.domain.settings.model.AboutInfo
import com.yet1other.bit.domain.settings.model.LiveHistory
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.feature.tab.settings.FakeBlocks
import com.yet1other.bit.feature.tab.settings.FakeVerified
import com.yet1other.bit.feature.tab.settings.page.OwnPage
import com.yet1other.bit.feature.tab.settings.page.privacy.blocked.BlockedPeersComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.blocked.DefaultBlockedPeersComponentFactory
import com.yet1other.bit.feature.tab.settings.page.privacy.blocked.store.BlockedPeersStoreFactory
import com.yet1other.bit.feature.tab.settings.page.privacy.store.PrivacyStoreFactory
import com.yet1other.bit.feature.tab.settings.page.privacy.verified.DefaultVerifiedPeersComponentFactory
import com.yet1other.bit.feature.tab.settings.page.privacy.verified.store.VerifiedPeersStoreFactory
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent
import com.yet1other.bit.feature.tab.settings.page.profile.PreviewEditProfileComponent
import com.yet1other.bit.feature.tab.settings.page.qr.PreviewQrCodeComponent
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class PrivacyPeersTest {
    private val main = UnconfinedTestDispatcher()
    private val blocks = FakeBlocks(ALEX to "Alex", SAM to "Sam")
    private val verified = FakeVerified(ALEX to "Alex", SAM to "Sam")
    private val lifecycle = LifecycleRegistry()
    private val back = BackDispatcher()
    private val outputs = mutableListOf<PrivacyComponent.Output>()

    /** The halves that were asked for, and what the last one tells its owner. */
    private val halves = mutableListOf<QrCodeComponent.Half>()
    private lateinit var fromScan: (QrCodeComponent.Output) -> Unit
    private val qrCode = QrCodeComponent.Factory { _, half, onOutput ->
        halves += half
        fromScan = onOutput
        PreviewQrCodeComponent()
    }
    private lateinit var fromEditProfile: (EditProfileComponent.Output) -> Unit
    private val editProfile = EditProfileComponent.Factory { _, onOutput ->
        fromEditProfile = onOutput
        PreviewEditProfileComponent()
    }

    /** No room left on the phone: a chat that is not there yet cannot be made. */
    private var full = false

    private val chats =
        object : ChatRepository {
            override fun chats(): Flow<List<ChatSummary>> = emptyFlow()

            override fun chat(id: ChatId): Flow<ChatHeader?> = emptyFlow()

            override suspend fun privateChat(peer: PeerId): ChatId? =
                if (full) throw NotStoredException(IllegalStateException()) else ChatId(peer.value ushr 48)

            override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?): SendResult =
                SendResult.Committed

            override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>) =
                SetReactionsResult.Committed

            override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit

            override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = null

            override suspend fun deleteMessages(chat: ChatId, keys: List<MessageKey>, forEveryone: Boolean) =
                DeleteMessagesResult.Committed(0)
        }

    private val settings =
        object : SettingsRepository {
            override val theme = MutableStateFlow(ThemeMode.System)

            override suspend fun setTheme(mode: ThemeMode) = Unit

            override val readReceipts = MutableStateFlow(true)

            override suspend fun setReadReceipts(on: Boolean) = Unit

            override val typingIndicator = MutableStateFlow(true)

            override suspend fun setTypingIndicator(on: Boolean) = Unit

            override val liveHistory = MutableStateFlow(LiveHistory.ClearOnLeave)

            override suspend fun setLiveHistory(history: LiveHistory) = Unit

            override val meshOn = MutableStateFlow(true)

            override suspend fun setMeshOn(on: Boolean) = Unit

            override val backgroundMesh = MutableStateFlow(true)

            override suspend fun setBackgroundMesh(on: Boolean) {
                backgroundMesh.value = on
            }

            override val about = AboutInfo(version = "1.0", protocolVersion = 1)
        }

    private val saved =
        object : SavedMessagesRepository {
            override suspend fun chat() = ChatId(1)

            override val summary = emptyFlow<SavedSummary>()

            override suspend fun save(items: List<SavedItem>) = true

            override val eraseOnWipe = MutableStateFlow(true)

            override suspend fun setEraseOnWipe(erase: Boolean) = Unit
        }

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(main)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    private fun page(): PrivacyComponent {
        lifecycle.resume()
        return DefaultPrivacyComponentFactory(
            PrivacyStoreFactory(DefaultStoreFactory(), settings, saved, blocks, verified),
            PrivacyPageFactories(
                blocked = DefaultBlockedPeersComponentFactory(BlockedPeersStoreFactory(DefaultStoreFactory(), blocks)),
                verified =
                    DefaultVerifiedPeersComponentFactory(
                        VerifiedPeersStoreFactory(DefaultStoreFactory(), verified),
                        chats,
                        qrCode,
                    ),
                editProfile = editProfile,
            ),
        )(DefaultComponentContext(lifecycle, backHandler = back)) {
            outputs += it
        }
    }

    private fun PrivacyComponent.list() =
        assertIs<PrivacyComponent.FullPage.Blocked>(pageSlot.value.child?.instance).component

    @Test
    fun somebodyUnblockedLeavesTheListAndUndoBlocksThemAgain() =
        runTest(main) {
            val page = page()
            page.onBlockedClicked()
            val list = page.list()
            val notices = mutableListOf<BlockedPeersComponent.Notice>()
            backgroundScope.launch { list.notices.collect { notices += it } }
            assertEquals(
                listOf(PeerName("Alex", "371C"), PeerName("Sam", "7C41")),
                list.model.value.peers?.map { it.name },
            )
            assertEquals("2026-12-25", list.model.value.peers?.first()?.since.toString())

            list.onUnblockClicked(PeerId(SAM shl 48))
            list.onUnblockClicked(PeerId(SAM shl 48))
            assertEquals(listOf("Alex"), list.model.value.peers?.map { it.name.nickname })
            assertEquals(1, page.model.value.blocked)
            val unblocked = BlockedPeersComponent.Notice.Unblocked(PeerId(SAM shl 48), PeerName("Sam", "7C41"))
            assertEquals(listOf<BlockedPeersComponent.Notice>(unblocked), notices)

            list.onUndoClicked(PeerId(SAM shl 48))
            assertEquals(2, page.model.value.blocked)

            list.onBackClicked()
            assertNull(page.pageSlot.value.child)
        }

    @Test
    fun aSecondTapDoesNotUnblockWhoTookThePlaceOfTheFirst() =
        runTest(main) {
            val page = page()
            page.onBlockedClicked()
            val list = page.list()

            list.onUnblockClicked(PeerId(ALEX shl 48))
            list.onUnblockClicked(PeerId(SAM shl 48))
            assertEquals(listOf("Sam"), list.model.value.peers?.map { it.name.nickname })

            advanceTimeBy(501)
            list.onUnblockClicked(PeerId(SAM shl 48))
            assertEquals(emptyList(), list.model.value.peers)
        }

    @Test
    fun anUnblockThatWasNotStoredKeepsTheRowAndSaysSo() =
        runTest(main) {
            blocks.full = true
            val page = page()
            page.onBlockedClicked()
            val list = page.list()
            val notices = mutableListOf<BlockedPeersComponent.Notice>()
            backgroundScope.launch { list.notices.collect { notices += it } }

            list.onUnblockClicked(PeerId(SAM shl 48))

            assertEquals(listOf<BlockedPeersComponent.Notice>(BlockedPeersComponent.Notice.NotSaved), notices)
            assertEquals(2, list.model.value.peers?.size)
        }

    @Test
    fun theVerifiedPeersAreCountedAndEachOpensItsProfile() =
        runTest(main) {
            val page = page()
            assertEquals(2, page.model.value.verified)
            page.onVerifiedClicked()
            val list = assertIs<PrivacyComponent.FullPage.Verified>(page.pageSlot.value.child?.instance).component
            assertEquals(
                listOf(PeerName("Alex", "371C"), PeerName("Sam", "7C41")),
                list.model.value.peers?.map { it.name },
            )
            assertEquals("2026-12-26", list.model.value.peers?.first()?.since.toString())

            verified.verified.value = verified.verified.value.drop(1)
            assertEquals(1, page.model.value.verified)
            assertEquals(listOf("Sam"), list.model.value.peers?.map { it.name.nickname })

            list.onPeerClicked(PeerId(SAM shl 48))
            assertEquals(listOf<PrivacyComponent.Output>(PrivacyComponent.Output.OpenProfile(ChatId(SAM))), outputs)
            assertNotNull(page.pageSlot.value.child, "Back from the profile returns to the list")
        }

    @Test
    fun aProfileWhoseChatCannotBeStoredDoesNotOpenAndSaysSo() =
        runTest(main) {
            full = true
            val page = page()
            page.onVerifiedClicked()
            val list = assertIs<PrivacyComponent.FullPage.Verified>(page.pageSlot.value.child?.instance).component
            var told = 0
            backgroundScope.launch { list.notSaved.collect { told++ } }

            list.onPeerClicked(PeerId(SAM shl 48))

            assertEquals(1, told)
            assertEquals(emptyList(), outputs)
        }

    @Test
    fun aBlockedPersonIsNotOnTheListOfTheVerifiedUntilUnblocked() =
        runTest(main) {
            verified.andBlocked(EVE, "Eve")
            val page = page()
            page.onVerifiedClicked()
            val list = assertIs<PrivacyComponent.FullPage.Verified>(page.pageSlot.value.child?.instance).component
            assertEquals(2, page.model.value.verified)
            assertEquals(listOf("Alex", "Sam"), list.model.value.peers?.map { it.name.nickname })

            verified.verified.value = verified.verified.value.map { it.copy(peer = it.peer.copy(blocked = false)) }
            assertEquals(3, page.model.value.verified)
            assertEquals(listOf("Alex", "Sam", "Eve"), list.model.value.peers?.map { it.name.nickname })
        }

    @Test
    fun verifySomebodyOpensTheCameraAndAScannedPersonsChat() =
        runTest(main) {
            val page = page()
            page.onVerifiedClicked()
            val list = assertIs<PrivacyComponent.FullPage.Verified>(page.pageSlot.value.child?.instance).component

            list.onVerifySomebodyClicked()
            assertEquals(listOf(QrCodeComponent.Half.Scan), halves)
            fromScan(QrCodeComponent.Output.OpenChat(ChatId(SAM)))
            assertEquals(
                listOf(PrivacyComponent.Output.Opening(OwnPage.QrCode), PrivacyComponent.Output.OpenChat(ChatId(SAM))),
                outputs,
            )

            // Back goes one page at a time: the camera, the list, and only then Privacy.
            assertTrue(back.back())
            assertNull(list.pageSlot.value.child)
            assertNotNull(page.pageSlot.value.child)
            assertTrue(back.back())
            assertNull(page.pageSlot.value.child)
            assertFalse(back.back())
        }

    @Test
    fun nameAndAvatarOpensEditProfile() =
        runTest(main) {
            val page = page()

            page.onEditProfileClicked()
            assertIs<PrivacyComponent.FullPage.EditProfile>(page.pageSlot.value.child?.instance)
            fromEditProfile(EditProfileComponent.Output.Closed)

            assertNull(page.pageSlot.value.child)
        }

    private companion object {
        const val EVE = 0x1B09L
        const val ALEX = 0x371CL
        const val SAM = 0x7C41L
    }
}
