package com.yet1other.bit.feature.block

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.Group
import com.yet1other.bit.domain.group.model.GroupCandidate
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.domain.peer.BlockRepository
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.BlockedPeer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent.Output
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class BlockPeerComponentTest {

    private val asked = mutableListOf<PeerId>()
    private val stored = CompletableDeferred<Boolean>()
    private val blocks =
        object : BlockRepository {
            override val blocked: Flow<List<BlockedPeer>> = emptyFlow()

            override suspend fun block(id: PeerId): Boolean {
                asked += id
                return stored.await()
            }

            override suspend fun unblock(id: PeerId): Boolean = error("not here")
        }
    private var shares: suspend () -> Boolean = { false }
    private val groups =
        object : GroupRepository {
            override suspend fun sharesGroupWith(peer: PeerId): Boolean = shares().also { assertEquals(SAM, peer) }

            override fun group(chat: ChatId): Flow<Group?> = emptyFlow()

            override fun candidates(chat: ChatId?): Flow<List<GroupCandidate>> = emptyFlow()

            override suspend fun create(name: String, avatar: Avatar?, members: Set<PeerId>): CreateGroupResult =
                error("not here")

            override suspend fun add(chat: ChatId, members: Set<PeerId>): GroupChangeResult = error("not here")

            override suspend fun remove(chat: ChatId, member: PeerId): GroupChangeResult = error("not here")

            override suspend fun rename(chat: ChatId, name: String): GroupChangeResult = error("not here")

            override suspend fun setAvatar(chat: ChatId, avatar: Avatar?): GroupChangeResult = error("not here")

            override suspend fun join(chat: ChatId): Boolean = error("not here")

            override suspend fun decline(chat: ChatId) = error("not here")

            override suspend fun leave(chat: ChatId) = error("not here")
        }

    private val lifecycle = LifecycleRegistry()
    private val outputs = mutableListOf<Output>()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        lifecycle.resume()
    }

    @AfterTest
    fun tearDown() {
        lifecycle.destroy()
        Dispatchers.resetMain()
    }

    private fun question(nickname: String? = "Sam") =
        DefaultBlockPeerComponentFactory(blocks, groups)(DefaultComponentContext(lifecycle), SAM, nickname) {
            outputs += it
        }

    @Test
    fun itAsksAboutThePersonByNameOrCode() {
        assertEquals(PeerName("Sam", "7C41"), question().model.value.name)
        assertEquals(PeerName(null, "7C41"), question(nickname = null).model.value.name)
        assertEquals(emptyList(), asked)
    }

    @Test
    fun itSaysWhenYouAreInAGroupTogether() {
        assertFalse(question().model.value.sharesGroup)
        shares = { true }
        assertTrue(question().model.value.sharesGroup)
    }

    @Test
    fun blockWaitsUntilItIsKnownWhetherYouShareAGroup() {
        val answer = CompletableDeferred<Boolean>()
        shares = answer::await
        val question = question()
        question.onBlockClicked()
        assertFalse(question.model.value.canBlock)
        assertEquals(emptyList(), asked)

        answer.complete(true)
        assertTrue(question.model.value.sharesGroup && question.model.value.canBlock)
        question.onBlockClicked()
        assertEquals(listOf(SAM), asked)
    }

    @Test
    fun blockingWorksWithoutTheNoteWhenThatCannotBeRead() {
        shares = { error("not read") }
        val question = question()
        assertFalse(question.model.value.sharesGroup)
        question.onBlockClicked()
        assertEquals(listOf(SAM), asked)
    }

    @Test
    fun itSaysBlockedOnlyOnceThatIsStored() {
        val question = question()
        question.onBlockClicked()
        question.onBlockClicked()
        question.onCancelClicked()

        assertEquals(listOf(SAM), asked)
        assertEquals(emptyList(), outputs)

        stored.complete(true)
        assertEquals(listOf<Output>(Output.Blocked), outputs)
    }

    @Test
    fun itSaysWhenThePhoneCouldNotStoreIt() {
        stored.complete(false)
        question().onBlockClicked()

        assertEquals(listOf<Output>(Output.NotSaved), outputs)
    }

    @Test
    fun cancelBlocksNobody() {
        question().onCancelClicked()

        assertEquals(listOf<Output>(Output.Cancelled), outputs)
        assertEquals(emptyList(), asked)
    }

    private companion object {
        val SAM = PeerId(0x7C41_0000_0000_0001)
    }
}
