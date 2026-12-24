package com.yet1other.bit.feature.profile

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.chat.DeleteMessagesResult
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.domain.chat.SetReactionsResult
import com.yet1other.bit.feature.profile.page.verify.PreviewVerifyComponent
import com.yet1other.bit.feature.profile.page.verify.VerifyComponent
import com.yet1other.bit.feature.profile.store.ProfileStoreFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileComponentTest {

    private val repository = object : ChatRepository {
        override fun chats(): Flow<List<ChatSummary>> = emptyFlow()
        override fun chat(id: ChatId): Flow<ChatHeader?> = MutableStateFlow(ChatHeader(id, ChatKind.Private("7C41"), nearby = true))
        override fun messages(id: ChatId): Flow<List<ChatMessage>> = emptyFlow()
        override suspend fun sendText(chat: ChatId, text: String, replyTo: com.yet1other.bit.domain.chat.MessageKey?): SendResult = SendResult.Committed
        override suspend fun setReactions(chat: ChatId, key: com.yet1other.bit.domain.chat.MessageKey, emoji: List<String>) = SetReactionsResult.Committed
        override suspend fun markRead(chat: com.yet1other.bit.domain.chat.ChatId) = Unit
        override suspend fun setTyping(chat: com.yet1other.bit.domain.chat.ChatId, typing: Boolean) = Unit
        override suspend fun setPinned(chats: Set<com.yet1other.bit.domain.chat.ChatId>, on: Boolean) = Unit
        override suspend fun setArchived(chats: Set<com.yet1other.bit.domain.chat.ChatId>, on: Boolean) = Unit
        override suspend fun setMuted(chats: Set<com.yet1other.bit.domain.chat.ChatId>, on: Boolean) = Unit
        override suspend fun messageDetails(chat: ChatId, key: com.yet1other.bit.domain.chat.MessageKey): com.yet1other.bit.domain.chat.MessageDetails? = null
        override suspend fun deleteMessages(chat: ChatId, keys: List<com.yet1other.bit.domain.chat.MessageKey>, forEveryone: Boolean) = DeleteMessagesResult.Committed(0)
    }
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
        DefaultProfileComponentFactory(ProfileStoreFactory(DefaultStoreFactory(), repository))(
            DefaultComponentContext(lifecycle),
            ChatId(3),
        ) { outputs += it }

    @Test
    fun messageOpensTheChatAndBackLeaves() {
        val profile = profile()

        profile.onActionClicked(ProfileComponent.ProfileAction.Message)
        profile.onBackClicked()

        assertEquals(listOf(ProfileComponent.Output.OpenChat(ChatId(3)), ProfileComponent.Output.Back), outputs)
    }

    @Test
    fun whatTheDefaultDoesNotOfferDoesNothing() {
        val profile = profile()

        profile.onActionClicked(ProfileComponent.ProfileAction.Verify)
        profile.onActionClicked(ProfileComponent.ProfileAction.Favorite)
        profile.onBlockClicked()
        profile.onMoreClicked()

        assertEquals(emptyList(), outputs)
        assertNull(profile.pageSlot.value.child)
        assertNull(profile.dialogSlot.value.child)
        assertNull(profile.menuSlot.value.child)
    }

    @Test
    fun thePreviewWalksTheMutualScan() {
        val profile = PreviewProfileComponent(state = PreviewProfileComponent.State.Favorite, onOutput = { outputs += it })

        profile.onActionClicked(ProfileComponent.ProfileAction.Verify)
        val verify = assertIs<ProfileComponent.Page.Verify>(profile.pageSlot.value.child?.instance).component
        verify.onCodeScanned("bitmessage:fp:7c41")
        assertEquals(VerifyComponent.Step.Waiting(PreviewVerifyComponent.CHECK_CODE), verify.model.value.step)

        verify.onActionClicked(VerifyComponent.VerifyAction.Cancel)
        assertNull(profile.pageSlot.value.child)
    }

    @Test
    fun thePreviewBlocksAfterTheDialog() {
        val profile = PreviewProfileComponent(state = PreviewProfileComponent.State.Favorite)

        profile.onBlockClicked()
        assertIs<ProfileComponent.Dialog.Block>(profile.dialogSlot.value.child?.instance).component.onBlockClicked()

        assertNull(profile.dialogSlot.value.child)
        assertEquals(ProfileComponent.Trust.Blocked, profile.model.value.trust)
        assertEquals(ProfileComponent.BlockRow.Unblock, profile.model.value.block)
    }
}
