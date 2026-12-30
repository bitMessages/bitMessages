package com.yet1other.bit.feature.profile.main.store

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
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.profile.main.ProfileComponent.Reach
import com.yet1other.bit.feature.profile.main.ProfileComponent.SeenTime
import com.yet1other.bit.feature.profile.main.ProfileComponent.Tile
import com.yet1other.bit.feature.profile.main.ProfileComponent.Verification
import com.yet1other.bit.feature.profile.main.mapper.toModel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileStoreTest {

    private val header = MutableStateFlow<ChatHeader?>(ChatHeader(ChatId(1), ChatKind.Private("7C41"), nearby = true))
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

            override suspend fun setMuted(chats: Set<com.yet1other.bit.domain.chat.model.ChatId>, on: Boolean) = Unit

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
    private val blocks =
        object : BlockRepository {
            override val blocked: Flow<List<BlockedPeer>> = emptyFlow()

            override suspend fun block(id: PeerId): Boolean = error("the dialog blocks")

            override suspend fun unblock(id: PeerId): Boolean = true
        }
    private lateinit var store: ProfileStore

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
        store = ProfileStoreFactory(DefaultStoreFactory(), repository, blocks).create(ChatId(1))
    }

    @AfterTest
    fun tearDown() {
        store.dispose()
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    private fun model() = store.state.toModel(TimeZone.UTC, NOW)

    @Test
    fun thePeerHasItsCodeColourAndReach() {
        val model = model()

        assertEquals(PeerName(null, "7C41"), model.peer.name)
        assertNull(model.peer.avatar)
        assertEquals("7", model.peer.initial)
        assertEquals(0x7C % 8, model.peer.colorIndex)
        assertEquals(Reach.Nearby, model.reach)
        assertNull(model.verification, "nobody is known behind the code")
        assertNull(model.block)
        assertFalse(model.hasMenu)
    }

    @Test
    fun itShowsTheNicknameTheAvatarAndTheVerificationAndFollowsThem() {
        header.value = ChatHeader(ChatId(1), ChatKind.Private("7C41"), nearby = true, peer = SAM.copy(verified = true))

        val model = model()
        assertEquals(PeerName("sam", "7C41"), model.peer.name)
        assertEquals("S", model.peer.initial)
        assertEquals(Avatar.Shape(index = 3, color = 9), model.peer.avatar)
        assertEquals(Verification.Verified, model.verification)

        val fox = Avatar.Emoji(index = 5, color = 1)
        header.value = header.value?.copy(peer = SAM.copy(nickname = "Sammy", avatar = fox))
        val renamed = model()
        assertEquals(PeerName("Sammy", "7C41") to fox, renamed.peer.name to renamed.peer.avatar)
        assertEquals(Verification.NotVerified, renamed.verification)
    }

    @Test
    fun outOfRangeSaysSinceWhen() {
        fun reach(lastSeen: Instant?): Reach {
            header.value =
                ChatHeader(ChatId(1), ChatKind.Private("7C41"), nearby = false, peer = SAM.copy(lastSeen = lastSeen))
            return model().reach
        }
        assertEquals(Reach.OutOfRange(null), reach(null))
        assertEquals(Reach.OutOfRange(SeenTime.Today("09:05")), reach(Instant.parse("2026-03-12T09:05:00Z")))
        assertEquals(
            Reach.OutOfRange(SeenTime.ThisWeek(DayOfWeek.MONDAY)),
            reach(Instant.parse("2026-03-09T20:00:00Z")),
        )
        assertEquals(
            Reach.OutOfRange(SeenTime.Earlier(LocalDate(2026, 3, 1))),
            reach(Instant.parse("2026-03-01T20:00:00Z")),
        )
    }

    @Test
    fun theTilesAreWhatTheChatCanDo() {
        assertEquals(listOf(Tile.Message, Tile.Mute, Tile.Search), model().tiles)

        header.value = header.value?.copy(muted = true)
        assertEquals(listOf(Tile.Message, Tile.Unmute, Tile.Search), model().tiles)

        header.value = header.value?.copy(kind = ChatKind.Live)
        assertEquals(listOf(Tile.Message), model().tiles)
    }

    @Test
    fun aGoneChatHasNothingToShow() {
        assertTrue(model().read)
        header.value = null

        assertEquals(emptyList(), model().tiles)
        assertFalse(model().read)
    }

    private companion object {
        val NOW = Instant.parse("2026-03-12T12:00:00Z")
        val SAM =
            Peer(
                PeerId(0x7C41_0000_0000_0001),
                "sam",
                Avatar.Shape(index = 3, color = 9),
                verified = false,
                favorite = false,
                blocked = false,
                lastSeen = null,
                known = true,
            )
    }
}
