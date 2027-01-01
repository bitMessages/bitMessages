package com.yet1other.bit.data.group

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.crypto.KeyPair
import com.yet1other.bit.data.NoFiles
import com.yet1other.bit.data.chat.DefaultChatDraftRepository
import com.yet1other.bit.data.chat.DefaultChatRepository
import com.yet1other.bit.data.chat.history.DefaultChatHistoryRepository
import com.yet1other.bit.data.live.NoLiveChat
import com.yet1other.bit.data.live.NoMessaging
import com.yet1other.bit.data.saved.DefaultSavedMessagesRepository
import com.yet1other.bit.data.settings.FakeSettingsRepository
import com.yet1other.bit.data.space
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.ProvenPeer
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.group.model.GroupContent
import com.yet1other.bit.database.group.model.GroupListRow
import com.yet1other.bit.database.group.model.GroupMessageKind
import com.yet1other.bit.database.group.model.GroupPerson
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.database.group.model.LinePerson
import com.yet1other.bit.database.group.model.NewGroupLine
import com.yet1other.bit.database.group.model.NewGroupPacket
import com.yet1other.bit.database.group.model.NewGroupText
import com.yet1other.bit.database.peer.AnnouncedPeer
import com.yet1other.bit.domain.audio.EncodedVoice
import com.yet1other.bit.domain.chat.model.ChatDraft
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.ChatNote
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.chat.model.EditResult
import com.yet1other.bit.domain.chat.model.GroupEvent
import com.yet1other.bit.domain.chat.model.HistoryPlace
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.GroupCandidate
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.domain.group.model.GroupDelivery
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.AvatarSeed
import com.yet1other.bit.domain.peer.model.PeerId as DomainPeerId
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.IdentityKeys
import com.yet1other.bit.vault.KeyVault
import com.yet1other.bit.vault.KeyVaultResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/**
 * A group as one more kind of chat, over a real database: every source that a private chat uses. This phone is index 0,
 * "Me".
 */
class GroupChatTest {

    private object OwnVault : KeyVault {
        private val keys =
            IdentityKeys(
                KeyPair(ByteArray(32) { 9 }, ByteArray(32) { 9 }),
                KeyPair(ByteArray(32) { 8 }, ByteArray(32) { 8 }),
            )

        override suspend fun identity(): KeyVaultResult<IdentityKeys> = KeyVaultResult.Present(keys)

        override suspend fun createIdentity(): KeyVaultResult<IdentityKeys> = error("not asked")
    }

    private class Fixture(
        val daos: DatabaseDaos,
        val messaging: NoMessaging,
        dispatchers: AppDispatchers,
        val scope: TestScope,
    ) {
        val wall = WallClock { 1_000 }
        val engine =
            FakeGroupMessaging().also {
                it.delete = { chat, ids -> daos.groups.delete(chat, ids.map { id -> id.toBytes() }) }
            }
        private val saved =
            DefaultSavedMessagesRepository(daos.saved, daos.settings, wall, RandomBytes { ByteArray(it) }, NoFiles)
        private val groups =
            DefaultGroupChat(daos.groups, daos.groupHistory, engine, OwnPeer(OwnVault, daos.identities))
        val repository = DefaultGroupRepository(daos.groups, engine, OwnPeer(OwnVault, daos.identities), dispatchers)
        val chats =
            DefaultChatRepository(
                daos.chats,
                daos.messages,
                messaging,
                FakeSettingsRepository(),
                saved,
                NoLiveChat,
                groups,
                OwnVault,
                dispatchers,
                wall,
            )
        val history =
            DefaultChatHistoryRepository(
                daos.history,
                daos.messages,
                daos.events,
                messaging,
                FakeSettingsRepository(),
                saved,
                NoLiveChat,
                groups,
                space(),
                dispatchers,
                WallClock { 1 },
            )
        val drafts = DefaultChatDraftRepository(daos.drafts, dispatchers)

        fun id(n: Int) = ByteArray(16) { n.toByte() }

        fun key(n: Int) = MessageKey(id(n).toHex())

        fun fingerprint(person: Int) = ByteArray(32) { (person * 16 + 1).toByte() }

        fun peerId(person: Int) = PeerId.of(fingerprint(person).copyOf(8))

        suspend fun group(
            size: Int = 3,
            membership: String = GroupState.MEMBER,
            lines: List<NewGroupLine> = emptyList(),
        ): ChatId {
            val people =
                (0 until size).map { GroupPerson(it, 1, fingerprint(it), ByteArray(32), ByteArray(32), "P$it") }
            val list = GroupListRow("Hike", 1, 1, ByteArray(32), ByteArray(8), people, me = 0)
            return ChatId(
                assertNotNull(
                    daos.groups.create(id(203), id(201), membership, list, (0 until size).toSet(), lines, nowMs = 1),
                ),
            )
        }

        fun line(n: Int, kind: String, by: Int?, at: Long, body: String = "", people: List<Int?> = emptyList()) =
            NewGroupLine(
                id(n),
                kind,
                by?.let { fingerprint(it).copyOf(16) },
                by?.let { "P$it" },
                at,
                body,
                people.map { who -> LinePerson(who?.let { fingerprint(it).copyOf(16) }, who?.let { "P$it" }) },
            )

        /** Somebody this phone had a session with, who announced [name]. */
        suspend fun peer(person: Int, name: String, capabilities: Int? = null) {
            daos.chats.recordPeer(
                ProvenPeer(peerId(person).toBytes(), fingerprint(person), ByteArray(32), ByteArray(32), capabilities),
                1,
            )
            daos.peers.setAnnounced(AnnouncedPeer(fingerprint(person), name, null, 1))
        }

        suspend fun hear(
            chat: ChatId,
            n: Int,
            author: Int,
            counter: Long,
            at: Long,
            body: String = "text $n",
            replyTo: Int? = null,
            kind: String = GroupMessageKind.TEXT,
        ) =
            daos.groups.received(
                chat.value,
                NewGroupPacket(1, author, counter, ByteArray(1), at),
                GroupContent.Text(
                    NewGroupText(
                        id(n),
                        fingerprint(author).copyOf(16),
                        "P$author",
                        counter,
                        body,
                        replyTo?.let(::id),
                        at,
                        at,
                        kind = kind,
                    ),
                ),
            )

        suspend fun say(chat: ChatId, n: Int, counter: Long, at: Long, replyTo: Int? = null) =
            daos.groups.sent(
                chat.value,
                listOf(NewGroupPacket(1, 0, counter, ByteArray(1), at)),
                NewGroupText(id(n), null, null, counter, "mine $n", replyTo?.let(::id), at, null),
                at,
            )

        suspend fun window(chat: ChatId) = history.history(chat, HistoryPlace.Newest).window.first()
    }

    private fun groups(block: suspend Fixture.() -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher)
        val daos =
            DatabaseDaos.create(
                AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver),
                dispatchers,
            )
        daos.identities.create("Me", null, 1)
        Fixture(daos, NoMessaging(), dispatchers, this).block()
    }

    @Test
    fun aGroupStandsAmongTheChatsByItsTime() = groups {
        val private = daos.chats.ensurePrivateChat(ByteArray(8) { 7 }, 50)
        val group = group()
        assertEquals(listOf(private, group.value), chats.chats().first().map { it.id.value })
        engine.reachable.value = setOf(peerId(1), peerId(0), PeerId.of(ByteArray(8) { 7 }))
        hear(group, 1, author = 2, counter = 1, at = 60)

        val row = chats.chats().first().first()
        assertEquals(group, row.id)
        assertNull(row.peer)
        assertTrue(row.nearby)
        assertEquals(1, row.unread)
        val summary = assertNotNull(row.group)
        assertEquals(
            listOf<Any>("Hike", 3, 1, GroupMembership.Member),
            listOf(summary.name, summary.members, summary.reachable, summary.membership),
        )
        assertEquals(Avatar.Shape(43, 26), summary.avatar, "nothing chosen: of the group's id")
        assertEquals("P2" to "text 1", row.lastMessage?.author?.nickname to row.lastMessage?.text)
        assertFalse(row.lastMessage!!.mine)

        val header = assertNotNull(chats.chat(group).first())
        assertEquals(ChatKind.Group, header.kind)
        assertEquals(summary, header.group)
    }

    /**
     * Also those that [chats] leaves out or never had: the settings list them all, and unmuting is the only way out.
     */
    @Test
    fun theMutedChatsAreThereWithoutAMessageToo() = groups {
        suspend fun muted() = chats.mutedChats().first().map { it.id }
        val opened = ChatId(daos.chats.openPrivateChat(ByteArray(8) { 7 }, 1))
        val old = ChatId(daos.chats.ensurePrivateChat(ByteArray(8) { 6 }, 40))
        val new = ChatId(daos.chats.ensurePrivateChat(ByteArray(8) { 5 }, 50))
        val loud = ChatId(daos.chats.ensurePrivateChat(ByteArray(8) { 4 }, 60))
        val group = group()
        assertEquals(emptyList(), muted())

        chats.setMuted(setOf(opened, old, new, group), on = true)
        hear(group, 1, author = 2, counter = 1, at = 45)
        assertEquals(listOf(new, group, old, opened), muted(), "as chats(), by time")
        assertEquals(
            listOf(loud, new, group, old),
            chats.chats().first().map { it.id },
            "the one that was only opened stays out",
        )
        assertTrue(chats.mutedChats().first().all { it.muted })
        daos.blocks.block(ByteArray(8) { 6 }, 1)
        assertEquals(
            chats.chats().first().filter { it.muted },
            chats.mutedChats().first().dropLast(1),
            "the same rows, somebody blocked too",
        )

        chats.setMuted(setOf(opened, new, group), on = false)
        assertEquals(listOf(old), muted())
        chats.setMuted(setOf(old), on = false)
        assertEquals(emptyList(), muted())
    }

    @Test
    fun theNameAPhoneAnnouncedStandsBeforeTheOneInTheList() = groups {
        val group = group()
        daos.peers.setAnnounced(AnnouncedPeer(fingerprint(1), "Alex", 0x100501, 1))
        hear(group, 1, author = 1, counter = 1, at = 60)
        assertEquals("P1", chats.chats().first().single().lastMessage?.author?.nickname, "no row for them")
        daos.chats.ensurePrivateChat(fingerprint(1).copyOf(8), 5)
        daos.peers.setAnnounced(AnnouncedPeer(fingerprint(1), "Alex", 0x100501, 1))
        assertEquals("Alex", chats.chats().first().first { it.id == group }.lastMessage?.author?.nickname)
        assertEquals("Alex", (window(group).entries.single() as ChatMessage).author?.nickname)
    }

    @Test
    fun theHistoryHasAuthorsQuotesTicksAndLines() = groups {
        val group =
            group(
                lines =
                    listOf(
                        line(90, GroupMessageKind.CREATED, null, at = 1, body = "Hike"),
                        line(91, GroupMessageKind.INVITED, null, at = 2, people = listOf(1, 2)),
                    ),
            )
        hear(group, 1, author = 1, counter = 1, at = 10)
        say(group, 2, counter = 1, at = 20, replyTo = 1)
        hear(group, 3, author = 2, counter = 1, at = 30, replyTo = 2)
        hear(group, 4, author = 2, counter = 2, at = 40, body = "", kind = GroupMessageKind.UNKNOWN)
        daos.groups.has(group.value, 1, member = 1, mapOf(0 to 1))
        daos.groups.removed(
            group.value,
            2,
            line(92, GroupMessageKind.REMOVED, by = 1, at = 50, people = listOf(null)),
            50,
        )

        val entries = window(group).entries
        assertEquals(GroupEvent.Created("Hike"), assertIs<ChatNote.InGroup>(entries[0]).what)
        assertNull(assertIs<ChatNote.InGroup>(entries[0]).by, "you")
        assertEquals(
            listOf("P1", "P2"),
            assertIs<GroupEvent.Invited>(assertIs<ChatNote.InGroup>(entries[1]).what).people.map { it.nickname },
        )
        val theirs = assertIs<ChatMessage>(entries[2])
        assertEquals("P1" to null, theirs.author?.nickname to theirs.status)
        assertNull(theirs.groupDelivery)
        val mine = assertIs<ChatMessage>(entries[3])
        assertTrue(mine.mine)
        assertEquals(DeliveryStatus.Sent to GroupDelivery(1, 2), mine.status to mine.groupDelivery)
        assertEquals("text 1" to "P1", mine.replyTo?.text to mine.replyTo?.author?.nickname)
        assertEquals(true, assertIs<ChatMessage>(entries[4]).replyTo?.mine)
        assertTrue(assertIs<ChatMessage>(entries[5]).needsUpdate)
        val removed = assertIs<GroupEvent.Removed>(assertIs<ChatNote.InGroup>(entries[6]).what)
        assertEquals(true to "Me", removed.you to removed.person.nickname)
        assertEquals("P1", assertIs<ChatNote.InGroup>(entries[6]).by?.nickname)
        assertEquals(GroupMembership.Removed, chats.chat(group).first()?.group?.membership)

        daos.groups.has(group.value, 1, member = 2, mapOf(0 to 1))
        assertEquals(DeliveryStatus.Delivered, history.message(group, key(2)).first()?.status)
    }

    @Test
    fun messageInfoSaysWhoHasIt() = groups {
        val group = group()
        say(group, 1, counter = 1, at = 20)
        daos.groups.has(group.value, 1, member = 1, mapOf(0 to 1))
        val details = assertNotNull(chats.messageDetails(group, key(1)))
        assertEquals(listOf("P2" to false, "P1" to true), details.receipts.map { it.peer.nickname to it.delivered })
        hear(group, 2, author = 1, counter = 1, at = 30)
        val theirs = assertNotNull(chats.messageDetails(group, key(2)))
        assertEquals(30L to 0, theirs.receivedAt?.toEpochMilliseconds() to theirs.receipts.size)
        assertNull(chats.messageDetails(group, key(3)))
        assertNull(chats.messageDetails(group, MessageKey("no id")))
    }

    @Test
    fun searchReadingAndDraftsWorkAsInAPrivateChat() = groups {
        val group = group(lines = listOf(line(90, GroupMessageKind.CREATED, null, at = 1, body = "Hike")))
        hear(group, 1, author = 1, counter = 1, at = 10, body = "Привет всем")
        hear(group, 2, author = 2, counter = 1, at = 20, body = "hike at 9")
        assertEquals(listOf(key(1)), history.search(group, "ПРИВЕТ").first())
        assertEquals(listOf(key(2)), history.search(group, "Hike").first(), "a line is not searched")

        assertEquals(key(1), history.history(group, HistoryPlace.FirstUnread).window.first().unread?.first)
        history.markRead(group, key(1))
        assertEquals(1, window(group).unreadNow)
        history.markRead(group, key(2))
        assertEquals(0, chats.chats().first().single().unread)

        drafts.setDraft(group, ChatDraft("half", key(2), Instant.fromEpochMilliseconds(5)))
        assertEquals(key(2), drafts.drafts.first()[group]?.replyTo)
        assertEquals(
            DeleteMessagesResult.Committed(1),
            chats.deleteMessages(group, listOf(key(2), key(2), key(7)), forEveryone = false),
        )
        assertEquals(
            "half" to null,
            drafts.drafts.first()[group]?.let { it.text to it.replyTo },
            "the quoted text went",
        )
        assertEquals(DeleteMessagesResult.Committed(2), history.clear(group), "the line too")
        assertEquals(emptyList(), window(group).entries)
        assertNotNull(chats.chat(group).first(), "the group stays")
    }

    @Test
    fun anInvitationShowsNoMessage() = groups {
        val group = group(membership = GroupState.INVITED)
        hear(group, 1, author = 1, counter = 1, at = 10)
        val row = chats.chats().first().single()
        assertEquals(GroupMembership.Invited, row.group?.membership)
        assertNull(row.lastMessage)
        assertEquals(1, row.unread)
    }

    /** NoMessaging fails the test when a call for a group reaches the private side. */
    @Test
    fun whatAGroupCannotDoIsRefusedHere() = groups {
        val group = group()
        say(group, 1, counter = 1, at = 20)
        assertEquals(DeleteMessagesResult.NotOwn, chats.deleteMessages(group, listOf(key(1)), forEveryone = true))
        assertEquals(EditResult.NotAllowed, chats.editText(group, key(1), "x"))
        assertEquals(SetReactionsResult.Invalid, chats.setReactions(group, key(1), listOf("A")))
        assertEquals(SendResult.NotAllowed, chats.sendVoice(group, EncodedVoice(ByteArray(3), 20, listOf(1)), null))
        assertEquals(SendResult.NotAllowed, chats.sendPhotos(group, emptyList(), "", null))
        assertEquals(SendResult.NotAllowed, chats.sendFile(group, "/x", "x", "", null))
        assertEquals(SendResult.NotAllowed, chats.sendAgain(group, key(1)))
        assertNull(chats.voiceContent(group, key(1)))
        assertNull(chats.photoContent(group, key(1)))
        assertNull(chats.openableFile(group, key(1)))
        chats.acceptFile(group, key(1))
        chats.cancelFile(group, key(1))
        chats.setTyping(group, true)
        chats.markOpened(group)
        assertEquals(1, window(group).entries.size)
    }

    @Test
    fun anOpenInvitationIsUnreadUntilTheChatIsOpened() = groups {
        val group = group(membership = GroupState.INVITED)
        suspend fun unread() = chats.chats().first().single().unread
        assertEquals(1, unread())
        chats.markOpened(group)
        assertEquals(0, unread())
        // Taken out, and added again.
        val you = listOf<Int?>(null)
        daos.groups.removed(group.value, 2, line(80, GroupMessageKind.REMOVED, by = 1, at = 5, people = you), 5)
        val people =
            (0 until 3).map {
                GroupPerson(it, if (it == 0) 3 else 1, fingerprint(it), ByteArray(32), ByteArray(32), "P$it")
            }
        val anew = GroupListRow("Hike", 3, 2, ByteArray(32), ByteArray(8), people, me = 0)
        assertTrue(
            daos.groups.change(
                group.value,
                anew,
                emptySet(),
                listOf(line(81, GroupMessageKind.INVITED, by = 1, at = 6, people = you)),
                6,
                GroupState.INVITED,
            ),
        )
        assertEquals(1, unread())
        // Join without opening it: from here on the texts count.
        assertTrue(
            daos.groups.join(
                group.value,
                line(82, GroupMessageKind.JOINED, by = null, at = 7),
                NewGroupPacket(2, 0, 1, ByteArray(1), 7),
            ),
        )
        assertEquals(0, unread())
    }

    @Test
    fun theAvatarTheCreatorChoseIsDrawnAndAnUnknownOneIsTheDefault() = groups {
        val group = group()
        val people = (0 until 3).map { GroupPerson(it, 1, fingerprint(it), ByteArray(32), ByteArray(32), "P$it") }
        var revision = 1L
        suspend fun chosen(seed: Int) {
            val list = GroupListRow("Hike", ++revision, 1, ByteArray(32), ByteArray(8), people, me = 0, avatar = seed)
            assertTrue(
                daos.groups.change(
                    group.value,
                    list,
                    emptySet(),
                    listOf(line(revision.toInt(), GroupMessageKind.AVATAR, by = 1, at = revision)),
                    revision,
                ),
            )
        }
        suspend fun drawn() =
            listOf(
                    chats.chats().first().single().group,
                    chats.chat(group).first()?.group,
                    repository.group(group).first()?.summary,
                )
                .map { it?.avatar }
                .distinct()
                .single()
        for (avatar in listOf(Avatar.Emoji(4, 27), Avatar.Letter(3), Avatar.Shape(79, 0))) {
            chosen(AvatarSeed.of(avatar).bits)
            assertEquals(avatar, drawn())
        }
        // A later version, a color and an emoji this one does not have, and "nothing".
        for (seed in listOf(0x40_0000, 0x00_001C, 0x10_5000, 0xFF_FFFF)) {
            chosen(seed)
            assertEquals(Avatar.Shape(43, 26), drawn())
            assertEquals(seed.toLong(), daos.groups.byId(id(203))?.avatar, "as it came")
        }
        assertEquals(GroupEvent.AvatarChanged, (window(group).entries.last() as ChatNote.InGroup).what)
    }

    @Test
    fun theChoiceGoesToTheEngineAsItsThreeBytes() = groups {
        val group = group()
        repository.setAvatar(group, Avatar.Emoji(5, 6))
        repository.setAvatar(group, null)
        repository.create("New", Avatar.Letter(2), emptySet())
        assertEquals(
            listOf("avatar ${group.value} ${0x10_0506}", "avatar ${group.value} null", "create New 0 ${0x20_0002}"),
            engine.asked,
        )
    }

    @Test
    fun anOpenInvitationSaysWhoseItIs() = groups {
        val people =
            listOf(1, 0, 2).mapIndexed { index, who ->
                GroupPerson(index, 1, fingerprint(who), ByteArray(32), ByteArray(32), "P$who")
            }
        val list = GroupListRow("Hike", 1, 1, ByteArray(32), ByteArray(8), people, me = 1)
        val chat =
            ChatId(
                assertNotNull(
                    daos.groups.create(id(203), id(201), GroupState.INVITED, list, setOf(0), emptyList(), nowMs = 1),
                ),
            )
        suspend fun summaries() =
            listOf(
                chats.chats().first().first { it.id == chat }.group,
                chats.chat(chat).first()?.group,
                repository.group(chat).first()?.summary,
            )
        assertEquals(List(3) { "P1" }, summaries().map { it?.inviter?.nickname }, "the name in the list")
        assertEquals(listOf(3 to 2), summaries().map { it?.members to it?.invited }.distinct())
        daos.chats.ensurePrivateChat(peerId(1).toBytes(), 1)
        daos.peers.setAnnounced(AnnouncedPeer(fingerprint(1), "Alex", 0x100501, 1))
        val inviter = summaries().map { it?.inviter }.distinct().single()
        assertEquals("Alex" to Avatar.Emoji(5, 1), inviter?.nickname to inviter?.avatar)
        // Not of a group you made nor of one you joined.
        assertTrue(
            daos.groups.join(
                chat.value,
                line(82, GroupMessageKind.JOINED, by = null, at = 7),
                NewGroupPacket(1, 1, 1, ByteArray(1), 7),
            ),
        )
        assertEquals(listOf(null), summaries().map { it?.inviter }.distinct())
        assertEquals(listOf(1), summaries().map { it?.invited }.distinct())
        val page = assertNotNull(repository.group(chat).first())
        assertEquals(listOf(null), page.members.map { it.invitationArrived }.distinct(), "only its creator knows")
    }

    @Test
    fun theCreatorSeesWhichInvitationArrived() = groups {
        val people = (0 until 4).map { GroupPerson(it, 1, fingerprint(it), ByteArray(32), ByteArray(32), "P$it") }
        val list = GroupListRow("Hike", 1, 1, ByteArray(32), ByteArray(8), people, me = 0, avatar = 0x10_0203)
        val chat =
            ChatId(
                assertNotNull(
                    daos.groups.create(id(203), id(201), GroupState.MEMBER, list, setOf(0, 1), emptyList(), nowMs = 1),
                ),
            )
        daos.groups.confirmed(chat.value, 1, since = 1, revision = 1)
        daos.groups.confirmed(chat.value, 2, since = 1, revision = 1)
        val page = assertNotNull(repository.group(chat).first())
        assertEquals(
            listOf("Me" to null, "P1" to null, "P2" to true, "P3" to false),
            page.members.map { it.peer.nickname to it.invitationArrived },
        )
        assertEquals(4 to 2, page.summary.members to page.summary.invited)
        assertEquals(Avatar.Emoji(2, 3) to Avatar.Shape(43, 26), page.summary.avatar to page.defaultAvatar)
        assertNull(page.creatorWhoLeft)
    }

    @Test
    fun aCreatorWhoLeftIsNamedAndNoMember() = groups {
        val people =
            listOf(1, 0).mapIndexed { index, who ->
                GroupPerson(index, 1, fingerprint(who), ByteArray(32), ByteArray(32), "P$who")
            }
        val list = GroupListRow("Hike", 1, 1, ByteArray(32), ByteArray(8), people, me = 1)
        val chat =
            ChatId(
                assertNotNull(
                    daos.groups.create(id(203), id(201), GroupState.MEMBER, list, setOf(0, 1), emptyList(), nowMs = 1),
                ),
            )
        assertNull(repository.group(chat).first()?.creatorWhoLeft)
        daos.groups.received(
            chat.value,
            NewGroupPacket(1, 0, 1, ByteArray(1), 5),
            GroupContent.Left(line(83, GroupMessageKind.LEFT, by = 1, at = 5)),
        )
        val page = assertNotNull(repository.group(chat).first())
        assertEquals("P1" to listOf("Me"), page.creatorWhoLeft?.nickname to page.members.map { it.peer.nickname })
        assertEquals(1, page.summary.members)
    }

    @Test
    fun aTextGoesToTheEngineOfTheGroups() = groups {
        val group = group()
        assertEquals(SendResult.Committed, chats.sendText(group, "hello", key(1)))
        engine.send = SendResult.NotAllowed
        assertEquals(SendResult.NotAllowed, chats.sendText(group, "out", null))
        assertEquals(listOf("send ${group.value} hello true", "send ${group.value} out false"), engine.asked)
        engine.refuses = NotStoredException(Exception())
        assertFailsWith<NotStoredException> { chats.sendText(group, "x", null) }
    }

    @Test
    fun theMembersPageHasTheCreatorFirstAndSaysWhoIsHere() = groups {
        val group = group()
        // Somebody with a name of their own, that sorts after the other one.
        peer(1, "Zoe")
        engine.reachable.value = setOf(peerId(2), PeerId.of(ByteArray(8) { 7 }))
        val page = assertNotNull(repository.group(group).first())
        assertTrue(page.yours)
        assertEquals(listOf("Me", "P2", "Zoe"), page.members.map { it.peer.nickname })
        assertEquals(listOf(true, false, false), page.members.map { it.you })
        assertEquals(listOf(true, false, false), page.members.map { it.creator })
        assertEquals(listOf(true, true, false), page.members.map { it.reachable })
        assertEquals(1, page.summary.reachable)
        assertEquals(3, page.summary.members)
        assertNull(repository.group(ChatId(999)).first())
    }

    @Test
    fun theCandidatesAreThoseWithKeysAndThoseInReachStandFirst() = groups {
        val group = group()
        listOf(1 to "In", 4 to "Bob", 5 to "Ann", 7 to "Blocked").forEach { (n, name) ->
            peer(n, name, PeerCapabilities.GROUPS)
        }
        peer(6, "Old", PeerCapabilities.FILE)
        peer(9, "Unheard")
        daos.chats.ensurePrivateChat(peerId(8).toBytes(), 1) // no keys yet
        daos.blocks.block(peerId(7).toBytes(), 1)
        engine.reachable.value = setOf(peerId(4))
        val new = repository.candidates(null).first()
        assertEquals(listOf("Bob", "Ann", "In", "Old", "Unheard"), new.map { it.peer.nickname })
        assertEquals(
            listOf(null, null, null, GroupCandidate.Obstacle.NeedsUpdate, GroupCandidate.Obstacle.NeedsUpdate),
            new.map { it.obstacle },
        )
        assertEquals(listOf(true, false, false, false, false), new.map { it.reachable })
        assertEquals(
            GroupCandidate.Obstacle.AlreadyIn,
            repository.candidates(group).first().single { it.peer.nickname == "In" }.obstacle,
        )
    }

    @Test
    fun whileThePickerIsOpenThoseInReachWhoNeverSaidAreAsked() = groups {
        peer(4, "Bob", PeerCapabilities.GROUPS)
        peer(6, "Old", PeerCapabilities.FILE)
        peer(9, "Unheard")
        engine.reachable.value = setOf(peerId(4))
        val picker = scope.launch { repository.candidates(null).collect {} }
        scope.testScheduler.runCurrent()
        assertEquals(emptyList(), engine.asked, "nobody in reach needs it")
        engine.reachable.value = setOf(peerId(4), peerId(6), peerId(9))
        scope.testScheduler.runCurrent()
        assertEquals(listOf("meet 2"), engine.asked)
        picker.cancel()
        engine.reachable.value = setOf(peerId(9))
        scope.testScheduler.runCurrent()
        assertEquals(1, engine.asked.size, "only while it is open")
        // A later session says it, and it stays.
        peer(9, "Unheard", PeerCapabilities.GROUPS)
        assertNull(repository.candidates(null).first().single { it.peer.nickname == "Unheard" }.obstacle)
    }

    @Test
    fun whatTheEngineCannotStoreComesBackAsThat() = groups {
        val group = group()
        assertEquals(GroupChangeResult.Done, repository.add(group, setOf(DomainPeerId(4), DomainPeerId(5))))
        assertEquals(GroupChangeResult.NotAllowed, repository.rename(group, "New"))
        assertTrue(repository.join(group))
        repository.decline(group)
        assertEquals(
            listOf("add ${group.value} 2", "rename ${group.value} New", "join ${group.value}", "leave ${group.value}"),
            engine.asked,
        )
        engine.refuses = NotStoredException(Exception())
        assertEquals(CreateGroupResult.NotStored, repository.create("New", null, emptySet()))
        assertEquals(GroupChangeResult.NotStored, repository.remove(group, DomainPeerId(4)))
        assertFailsWith<NotStoredException> { repository.leave(group) }
    }
}
