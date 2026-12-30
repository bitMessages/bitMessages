package com.yet1other.bit.feature.profile.main

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.peer.BlockRepository
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.BlockedPeer
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.block.PreviewBlockPeerComponent
import com.yet1other.bit.feature.profile.dialog.unverify.DefaultUnverifyComponentFactory
import com.yet1other.bit.feature.profile.dialog.unverify.UnverifyComponent
import com.yet1other.bit.feature.profile.main.ProfileComponent.Tile
import com.yet1other.bit.feature.profile.main.ProfileComponent.Verification
import com.yet1other.bit.feature.profile.main.store.ProfileStoreFactory
import com.yet1other.bit.feature.profile.menu.more.DefaultProfileMenuComponentFactory
import com.yet1other.bit.feature.profile.menu.more.ProfileMenuComponent
import com.yet1other.bit.feature.profile.page.verify.FakeVerification
import com.yet1other.bit.feature.profile.page.verify.PreviewVerifyComponent
import com.yet1other.bit.feature.profile.page.verify.VerifyComponent
import com.yet1other.bit.feature.verify.main.PreviewConfirmCodeComponent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileComponentTest {

    private val repository =
        object : ChatRepository {
            override fun chats(): Flow<List<ChatSummary>> = emptyFlow()

            override fun chat(id: ChatId): Flow<ChatHeader?> = header

            override suspend fun sendText(
                chat: ChatId,
                text: String,
                replyTo: com.yet1other.bit.domain.chat.model.MessageKey?,
            ): SendResult = SendResult.Committed

            override suspend fun setReactions(
                chat: ChatId,
                key: com.yet1other.bit.domain.chat.model.MessageKey,
                emoji: List<String>,
            ) = SetReactionsResult.Committed

            override suspend fun setTyping(chat: com.yet1other.bit.domain.chat.model.ChatId, typing: Boolean) = Unit

            override suspend fun setPinned(chats: Set<com.yet1other.bit.domain.chat.model.ChatId>, on: Boolean) = Unit

            override suspend fun setArchived(chats: Set<com.yet1other.bit.domain.chat.model.ChatId>, on: Boolean) = Unit

            override suspend fun setMuted(chats: Set<com.yet1other.bit.domain.chat.model.ChatId>, on: Boolean) {
                assertEquals(setOf(ChatId(3)), chats)
                if (!stored) throw NotStoredException(Exception())
                header.value = header.value?.copy(muted = on)
            }

            override suspend fun messageDetails(
                chat: ChatId,
                key: com.yet1other.bit.domain.chat.model.MessageKey,
            ): com.yet1other.bit.domain.chat.model.MessageDetails? = null

            override suspend fun deleteMessages(
                chat: ChatId,
                keys: List<com.yet1other.bit.domain.chat.model.MessageKey>,
                forEveryone: Boolean,
            ) = DeleteMessagesResult.Committed(0)
        }
    private val header = MutableStateFlow<ChatHeader?>(ChatHeader(ChatId(3), ChatKind.Private("7C41"), nearby = true))
    private var stored = true
    private val blocks =
        object : BlockRepository {
            override val blocked: Flow<List<BlockedPeer>> = emptyFlow()

            override suspend fun block(id: PeerId): Boolean = set(id, true)

            override suspend fun unblock(id: PeerId): Boolean = set(id, false)

            private fun set(id: PeerId, on: Boolean): Boolean {
                assertEquals(SAM.id, id)
                if (stored) header.value = header.value?.copy(peer = SAM.copy(blocked = on))
                return stored
            }
        }
    private val verification = FakeVerification()
    private val lifecycle = LifecycleRegistry()
    private val outputs = mutableListOf<ProfileComponent.Output>()

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
        lifecycle.resume()
    }

    @AfterTest
    fun tearDown() {
        lifecycle.destroy()
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    private fun profile(): ProfileComponent =
        DefaultProfileComponentFactory(
            ProfileStoreFactory(DefaultStoreFactory(), repository, blocks),
            blockPeer = { _, _, _, onOutput ->
                PreviewBlockPeerComponent { output ->
                    if (output == BlockPeerComponent.Output.Blocked)
                        header.value = header.value?.copy(peer = SAM.copy(blocked = true))
                    onOutput(if (stored) output else BlockPeerComponent.Output.NotSaved)
                }
            },
            verify = { _, _, onOutput -> PreviewVerifyComponent(onOutput = onOutput) },
            moreMenu = DefaultProfileMenuComponentFactory(),
            unverify = DefaultUnverifyComponentFactory(verification),
        )(
            DefaultComponentContext(lifecycle),
            ChatId(3),
        ) {
            outputs += it
        }

    @Test
    fun messageAndSearchOpenTheChatAndBackLeaves() {
        val profile = profile()

        profile.onTileClicked(Tile.Message)
        profile.onTileClicked(Tile.Search)
        profile.onBackClicked()

        assertEquals(
            listOf(
                ProfileComponent.Output.OpenChat(ChatId(3)),
                ProfileComponent.Output.OpenSearch(ChatId(3)),
                ProfileComponent.Output.Back,
            ),
            outputs,
        )
    }

    @Test
    fun muteTurnsIntoUnmute() {
        val profile = profile()

        profile.onTileClicked(Tile.Mute)
        assertEquals(listOf(Tile.Message, Tile.Unmute, Tile.Search), profile.model.value.tiles)
        profile.onTileClicked(Tile.Mute)
        assertEquals(true, header.value?.muted, "it is not there now")

        profile.onTileClicked(Tile.Unmute)
        assertEquals(listOf(Tile.Message, Tile.Mute, Tile.Search), profile.model.value.tiles)
    }

    @Test
    fun itSaysWhenAMuteWasNotStored() =
        runTest(UnconfinedTestDispatcher()) {
            stored = false
            val profile = profile()
            var said = 0
            backgroundScope.launch { profile.notSaved.collect { said++ } }

            profile.onTileClicked(Tile.Mute)
            assertEquals(1, said)
            assertEquals(listOf(Tile.Message, Tile.Mute, Tile.Search), profile.model.value.tiles)
        }

    @Test
    fun beforeTheChatIsReadNoTileDoesAnything() {
        header.value = null
        val profile = profile()

        assertEquals(emptyList(), profile.model.value.tiles)
        Tile.entries.forEach(profile::onTileClicked)
        assertEquals(emptyList(), outputs)
    }

    @Test
    fun whatIsNotOfferedDoesNothing() {
        val profile = profile()

        profile.onVerifyClicked()
        profile.onBlockClicked()
        profile.onMoreClicked()

        assertEquals(emptyList(), outputs)
        assertNull(profile.pageSlot.value.child)
        assertNull(profile.dialogSlot.value.child)
        assertNull(profile.menuSlot.value.child)
    }

    private fun ProfileComponent.dialog() =
        (dialogSlot.value.child?.instance as? ProfileComponent.Dialog.Block)?.component

    @Test
    fun blockAsksFirstAndUnblockIsAtOnce() {
        header.value = header.value?.copy(peer = SAM)
        val profile = profile()

        profile.onBlockClicked()
        assertNotNull(profile.dialog()).onCancelClicked()
        assertNull(profile.dialog())
        assertEquals(ProfileComponent.BlockRow.Block, profile.model.value.block)

        profile.onBlockClicked()
        assertNotNull(profile.dialog()).onBlockClicked()
        assertNull(profile.dialog())
        assertEquals(ProfileComponent.BlockRow.Unblock, profile.model.value.block)
        assertEquals(ProfileComponent.Reach.Blocked, profile.model.value.reach)
        assertEquals(
            listOf(Tile.Message, Tile.Mute, Tile.Search),
            profile.model.value.tiles,
            "what stays on this phone stays",
        )

        profile.onBlockClicked()
        assertNull(profile.dialog())
        assertEquals(ProfileComponent.BlockRow.Block, profile.model.value.block)
    }

    @Test
    fun itSaysWhenAnUnblockOrABlockWasNotStored() =
        runTest(UnconfinedTestDispatcher()) {
            header.value = header.value?.copy(peer = SAM)
            stored = false
            val profile = profile()
            var said = 0
            backgroundScope.launch { profile.notSaved.collect { said++ } }

            profile.onBlockClicked()
            assertNotNull(profile.dialog()).onBlockClicked()
            assertNull(profile.dialog())
            assertEquals(1, said)

            header.value = header.value?.copy(peer = SAM.copy(blocked = true))
            profile.onBlockClicked()
            assertEquals(2, said)
        }

    private fun ProfileComponent.verifyPage() =
        (pageSlot.value.child?.instance as? ProfileComponent.Page.Verify)?.component

    @Test
    fun verifyOpensThePageAndIsNotThereForAVerifiedOrBlockedPeer() {
        val profile = profile()
        assertNull(profile.model.value.verification, "nobody is known behind the code")

        header.value = header.value?.copy(peer = SAM)
        profile.onVerifyClicked()
        assertNotNull(profile.verifyPage()).onCloseClicked()
        assertNull(profile.verifyPage())

        for (peer in
            listOf(SAM.copy(verified = true), SAM.copy(blocked = true), SAM.copy(verified = true, blocked = true))) {
            header.value = header.value?.copy(peer = peer)
            assertEquals(Verification.Verified.takeUnless { peer.blocked }, profile.model.value.verification)
            assertEquals(!peer.blocked, profile.model.value.hasMenu)
            profile.onVerifyClicked()
            assertNull(profile.verifyPage())
        }
    }

    @Test
    fun theVerifyPageLeadsToTheChatAndToTheBlockQuestion() {
        header.value = header.value?.copy(peer = SAM)
        val profile = profile()

        profile.onVerifyClicked()
        assertNotNull(profile.verifyPage()).onActionClicked(VerifyComponent.VerifyAction.MessagePeer)
        assertEquals(
            listOf(ProfileComponent.Output.OpeningVerify, ProfileComponent.Output.OpenChat(ChatId(3))),
            outputs,
        )
        assertNull(profile.verifyPage())

        profile.onVerifyClicked()
        profile.closeVerify()
        assertNull(profile.verifyPage())

        profile.onVerifyClicked()
        assertNotNull(profile.verifyPage()).onActionClicked(VerifyComponent.VerifyAction.BlockPeer)
        assertNull(profile.verifyPage())
        assertNotNull(profile.dialog())
    }

    @Test
    fun theMenuTakesAVerificationBackAfterAQuestion() =
        runTest(UnconfinedTestDispatcher()) {
            header.value = header.value?.copy(peer = SAM.copy(verified = true))
            val profile = profile()
            var said = 0
            backgroundScope.launch { profile.notSaved.collect { said++ } }
            fun ask(): UnverifyComponent {
                profile.onMoreClicked()
                val menu = assertIs<ProfileComponent.Menu.More>(profile.menuSlot.value.child?.instance).component
                assertEquals(listOf(ProfileMenuComponent.ProfileMenuItem.RemoveVerification), menu.model.value.items)
                menu.onItemClicked(ProfileMenuComponent.ProfileMenuItem.RemoveVerification)
                assertNull(profile.menuSlot.value.child)
                return assertIs<ProfileComponent.Dialog.Unverify>(profile.dialogSlot.value.child?.instance).component
            }

            ask().onCancelClicked()
            assertEquals(emptyList(), verification.unverified)
            ask().onRemoveClicked()
            assertEquals(listOf(SAM.id), verification.unverified)
            assertEquals(0, said)

            verification.stored = false
            ask().onRemoveClicked()
            assertEquals(1, said)
            assertNull(profile.dialogSlot.value.child)
        }

    @Test
    fun thePreviewWalksTheMutualScan() {
        val profile = PreviewProfileComponent(onOutput = { outputs += it })

        profile.onVerifyClicked()
        val verify = assertIs<ProfileComponent.Page.Verify>(profile.pageSlot.value.child?.instance).component
        verify.onCodeScanned("bitmessage:fp:7c41")
        assertEquals(VerifyComponent.Step.Waiting(PreviewConfirmCodeComponent.CHECK_CODE), verify.model.value.step)

        verify.onActionClicked(VerifyComponent.VerifyAction.Cancel)
        assertNull(profile.pageSlot.value.child)
    }

    @Test
    fun thePreviewBlocksAfterTheDialog() {
        val profile = PreviewProfileComponent()

        profile.onBlockClicked()
        assertIs<ProfileComponent.Dialog.Block>(profile.dialogSlot.value.child?.instance).component.onBlockClicked()

        assertNull(profile.dialogSlot.value.child)
        assertEquals(ProfileComponent.Reach.Blocked, profile.model.value.reach)
        assertNull(profile.model.value.verification)
        assertEquals(ProfileComponent.BlockRow.Unblock, profile.model.value.block)
    }

    private companion object {
        val SAM =
            Peer(
                PeerId(0x7C41_0000_0000_0001),
                "Sam",
                Avatar.Shape(index = 3, color = 9),
                verified = false,
                favorite = false,
                blocked = false,
                lastSeen = null,
                known = true,
            )
    }
}
