package com.yet1other.bit.database.group

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.group.model.ClosedEpoch
import com.yet1other.bit.database.group.model.GroupAnswerEvent
import com.yet1other.bit.database.group.model.GroupContent
import com.yet1other.bit.database.group.model.GroupListRow
import com.yet1other.bit.database.group.model.GroupMessageKind
import com.yet1other.bit.database.group.model.GroupMessageStatus
import com.yet1other.bit.database.group.model.GroupPerson
import com.yet1other.bit.database.group.model.GroupReceived
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.database.group.model.LinePerson
import com.yet1other.bit.database.group.model.NewGroupLine
import com.yet1other.bit.database.group.model.NewGroupPacket
import com.yet1other.bit.database.group.model.NewGroupText
import com.yet1other.bit.database.group.model.Renumbered
import com.yet1other.bit.database.group.model.Withdrawn
import com.yet1other.bit.database.live.LiveKind
import com.yet1other.bit.database.live.NewLiveEntry
import com.yet1other.bit.database.message.model.MessagePlace
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.measureTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** This phone is index 0 in every group here, unless a test says otherwise. */
class GroupDaoTest {

    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
        }
    private val database = AppDatabase(driver)
    private val hour = 60L * 60 * 1000

    private fun TestScope.daos() =
        DatabaseDaos.create(database, AppDispatchers(io = StandardTestDispatcher(testScheduler)))

    private fun id(n: Int) =
        ByteArray(16).also {
            it[14] = (n shr 8).toByte()
            it[15] = n.toByte()
            it[0] = 0x61
        }

    private fun fingerprint(person: Int) = ByteArray(32) { (person + 1).toByte() }

    private fun person(index: Int, since: Long = 1, who: Int = index) =
        GroupPerson(index, since, fingerprint(who), ByteArray(32) { 1 }, ByteArray(32) { 2 }, "P$who")

    private fun list(
        people: List<GroupPerson>,
        revision: Long = 1,
        epoch: Long = 1,
        name: String = "Hike",
        me: Int = 0,
    ) = GroupListRow(name, revision, epoch, ByteArray(32), ByteArray(8), people, me)

    private fun line(
        n: Int,
        kind: String,
        sender: Int? = null,
        people: List<LinePerson> = emptyList(),
        body: String = "",
        at: Long = 1,
    ) = NewGroupLine(id(n), kind, sender?.let { fingerprint(it).copyOf(16) }, sender?.let { "P$it" }, at, body, people)

    private suspend fun DatabaseDaos.group(
        size: Int = 3,
        joined: Set<Int> = (0 until size).toSet(),
        membership: String = GroupState.MEMBER,
        groupId: Int = 200,
    ): Long =
        assertNotNull(
            groups.create(
                id(groupId),
                id(201),
                membership,
                list((0 until size).map { person(it) }),
                joined,
                emptyList(),
                nowMs = 1,
            ),
        )

    private fun text(
        n: Int,
        counter: Long,
        sender: Int?,
        at: Long,
        received: Long? = sender?.let { at },
        parts: Int = 1,
        body: String = "text $n",
    ) =
        NewGroupText(
            id(n),
            sender?.let { fingerprint(it).copyOf(16) },
            sender?.let { "P$it" },
            counter,
            body,
            null,
            at,
            received,
            parts,
        )

    private fun packet(author: Int, counter: Long, at: Long = 10, epoch: Long = 1, first: Long = counter) =
        NewGroupPacket(epoch, author, counter, byteArrayOf(author.toByte(), counter.toByte()), at, first)

    private suspend fun DatabaseDaos.say(chat: Long, n: Int, counter: Long, at: Long, epoch: Long = 1) =
        groups.sent(chat, listOf(packet(0, counter, at, epoch)), text(n, counter, null, at), at)

    private suspend fun DatabaseDaos.hear(
        chat: Long,
        n: Int,
        author: Int,
        counter: Long,
        at: Long = 10L * counter,
        epoch: Long = 1,
    ) = groups.received(chat, packet(author, counter, at, epoch), GroupContent.Text(text(n, counter, author, at)))

    private suspend fun DatabaseDaos.bodies(chat: Long) =
        groupHistory.between(chat, MessagePlace.FIRST, MessagePlace.LAST).map { it.body }

    private suspend fun DatabaseDaos.tick(chat: Long) =
        groupHistory.between(chat, MessagePlace.FIRST, MessagePlace.LAST).last().let {
            "${it.delivered} of ${it.members}"
        }

    private suspend fun DatabaseDaos.here(chat: Long, author: Int, epoch: Long = 1) =
        groups.seenOfMember(chat, epoch, 0)[author] ?: 0

    private fun count(table: String): Long =
        driver
            .executeQuery(
                null,
                "SELECT count(*) FROM $table",
                {
                    it.next()
                    QueryResult.Value(it.getLong(0)!!)
                },
                0,
            )
            .value

    @Test
    fun aNewGroupHasItsRowItsPeopleAndItsLines() = runTest {
        val daos = daos()
        val lines =
            listOf(
                line(1, GroupMessageKind.CREATED, body = "Hike", at = 5),
                line(
                    2,
                    GroupMessageKind.INVITED,
                    people = listOf(LinePerson(fingerprint(1).copyOf(16), "P1"), LinePerson(null, null)),
                    at = 6,
                ),
            )
        val chat =
            assertNotNull(
                daos.groups.create(
                    id(200),
                    id(201),
                    GroupState.MEMBER,
                    list(listOf(person(0), person(1))),
                    setOf(0),
                    lines,
                    nowMs = 5,
                ),
            )

        val row = daos.groups.summaries().first().single()
        assertEquals(
            listOf<Any>(chat, "Hike", GroupState.MEMBER, 2L, 0L),
            listOf(row.chat_id, row.name, row.membership, row.members, row.unread),
        )
        assertNull(row.last_id, "a line is not the last message")
        assertTrue(daos.groups.isGroup(chat))
        val shown = daos.groups.members(chat).first()
        assertEquals(listOf(true to true, false to false), shown.map { it.you to it.joined })
        assertEquals(
            listOf(GroupMessageKind.CREATED, GroupMessageKind.INVITED),
            daos.groupHistory.between(chat, MessagePlace.FIRST, MessagePlace.LAST).map { it.kind },
        )
        val people = daos.groupHistory.people(chat, MessagePlace.FIRST, MessagePlace.LAST)
        assertEquals(listOf("P1", null), people.map { it.name })
        assertNull(people[1].person)

        assertNull(
            daos.groups.create(
                id(200),
                id(201),
                GroupState.MEMBER,
                list(listOf(person(0))),
                setOf(0),
                emptyList(),
                nowMs = 6,
            ),
            "one chat for a group",
        )
        assertEquals(1, count("chat"))
    }

    @Test
    fun aGroupIsNoPrivateNorLiveChat() = runTest {
        val daos = daos()
        val chat = daos.group()
        assertEquals(emptyList(), daos.chats.chatSummaries().first())
        assertNull(daos.chats.chat(chat).first())
        assertFalse(daos.live.isLiveChat(chat))
        assertFalse(daos.groups.isGroup(daos.chats.ensurePrivateChat(ByteArray(8) { 9 }, 1)))
    }

    @Test
    fun deliveredCountsWhoHadJoinedWhenTheTextWasSent() = runTest {
        val daos = daos()
        val chat = daos.group(size = 4, joined = setOf(0, 1, 2))
        daos.say(chat, 1, counter = 1, at = 10)
        assertEquals("0 of 2", daos.tick(chat))
        assertEquals(GroupMessageStatus.QUEUED, daos.groups.summaries().first().single().last_status)

        assertTrue(daos.groups.has(chat, 1, member = 1, mapOf(0 to 1)))
        assertFalse(daos.groups.has(chat, 1, member = 1, mapOf(0 to 1)), "no news, no write")
        assertEquals("1 of 2", daos.tick(chat))
        assertEquals(
            listOf("P2" to false, "P1" to true),
            daos.groups.receipts(chat, id(1)).map { it.nickname to it.delivered },
        )

        // 3 joins after it: it does not count for the first text and does for the next one, also when it has both.
        daos.groups.received(chat, packet(3, 1), GroupContent.Joined(line(50, GroupMessageKind.JOINED, sender = 3)))
        daos.groups.has(chat, 1, member = 3, mapOf(0 to 1))
        val row = daos.groups.summaries().first().single()
        assertEquals(1L to 2L, row.last_delivered to row.last_members)
        daos.say(chat, 2, counter = 2, at = 20)
        assertEquals("0 of 3", daos.tick(chat))
        assertEquals(setOf("P1", "P2", "P3"), daos.groups.receipts(chat, id(2)).map { it.nickname }.toSet())

        // 2 leaves after it: the second text still counts them, the next one does not.
        daos.groups.received(chat, packet(2, 1), GroupContent.Left(line(51, GroupMessageKind.LEFT, sender = 2)))
        assertEquals("0 of 3", daos.tick(chat))
        assertEquals(3, daos.groups.members(chat).first().size, "hidden at once")
        daos.say(chat, 3, counter = 3, at = 30)
        assertEquals("0 of 2", daos.tick(chat))
        daos.groups.markSent(chat, 1, counter = 4)
        assertEquals(
            GroupMessageStatus.QUEUED,
            daos.groups.summaries().first().single().last_status,
            "of another packet",
        )
        daos.groups.markSent(chat, 1, counter = 3)
        assertEquals(GroupMessageStatus.SENT, daos.groups.summaries().first().single().last_status)
    }

    @Test
    fun whatIsHereEndsAtTheFirstGap() = runTest {
        val daos = daos()
        val chat = daos.group()
        assertIs<GroupReceived.Stored>(daos.hear(chat, 1, author = 1, counter = 1))
        assertIs<GroupReceived.Stored>(daos.hear(chat, 3, author = 1, counter = 3))
        assertIs<GroupReceived.Stored>(daos.hear(chat, 4, author = 1, counter = 4))
        assertEquals(1, daos.here(chat, 1))
        assertEquals(GroupReceived.Known, daos.hear(chat, 13, author = 1, counter = 3), "beyond the gap")
        assertEquals(GroupReceived.Known, daos.hear(chat, 11, author = 1, counter = 1), "before it")
        assertIs<GroupReceived.Stored>(daos.hear(chat, 2, author = 1, counter = 2))
        assertEquals(4, daos.here(chat, 1))
        assertEquals(listOf("text 1", "text 2", "text 3", "text 4"), daos.bodies(chat))
        assertEquals(4, daos.groups.summaries().first().single().unread)
        assertEquals(
            listOf<Long>(3, 4),
            daos.groups.packetsAfter(chat, 1, author = 1, counter = 2, count = 9).map { it.counter },
        )
    }

    @Test
    fun aSkippedCounterIsNoGapAndALongRowOfThemIsRead() = runTest {
        val daos = daos()
        val chat = daos.group()
        for (n in 600 downTo 2) daos.hear(chat, n, author = 1, counter = n.toLong())
        assertEquals(0, daos.here(chat, 1))
        daos.hear(chat, 1, author = 1, counter = 1)
        assertEquals(600, daos.here(chat, 1))
        daos.groups.received(chat, packet(1, 617, first = 601), GroupContent.Text(text(617, 617, 1, at = 7000)))
        assertEquals(617, daos.here(chat, 1))
        daos.groups.received(chat, packet(1, 640, first = 619), GroupContent.Nothing)
        assertEquals(617, daos.here(chat, 1), "618 was used and is missing")
    }

    @Test
    fun aCounterNeverGoesDownAndNobodyRaisesOurs() = runTest {
        val daos = daos()
        val chat = daos.group()
        daos.say(chat, 1, counter = 1, at = 10)
        daos.groups.has(chat, 1, member = 1, mapOf(0 to 5, 2 to 7))
        assertFalse(daos.groups.has(chat, 1, member = 1, mapOf(0 to 4, 2 to 6)))
        assertEquals(mapOf(0 to 5L, 2 to 7L), daos.groups.seenOfMember(chat, 1, 1))
        assertEquals(mapOf(0 to 1L), daos.groups.seenOfMember(chat, 1, 0), "what we have is what we took ourselves")
        assertFalse(daos.groups.has(chat, 9, member = 1, mapOf(0 to 1)), "no such epoch")
    }

    @Test
    fun aLongTextShowsOnceEveryPartIsHere() = runTest {
        val daos = daos()
        val chat = daos.group()
        fun part(index: Int, count: Int = 3) =
            GroupContent.Part(index, count, "part$index ".encodeToByteArray()) { parts ->
                text(
                    1,
                    counter = 5,
                    sender = 1,
                    at = 10,
                    parts = count,
                    body = parts.joinToString("") { it.decodeToString() },
                )
            }
        assertNull(assertIs<GroupReceived.Stored>(daos.groups.received(chat, packet(1, 7), part(2))).text)
        assertNull(assertIs<GroupReceived.Stored>(daos.groups.received(chat, packet(1, 5), part(0))).text)
        assertEquals(emptyList(), daos.bodies(chat))
        assertNotNull(assertIs<GroupReceived.Stored>(daos.groups.received(chat, packet(1, 6), part(1))).text)
        assertEquals(listOf("part0 part1 part2 "), daos.bodies(chat))
        assertEquals(0, count("group_packet WHERE part_body IS NOT NULL"), "the text is in one place")
        assertEquals(3, count("group_packet"))
    }

    @Test
    fun partsThatDisagreeAreNoText() = runTest {
        val daos = daos()
        val chat = daos.group()
        fun part(index: Int, count: Int) = GroupContent.Part(index, count, ByteArray(1)) { error("never whole") }
        daos.groups.received(chat, packet(1, 1), part(0, 2))
        daos.groups.received(chat, packet(1, 2), part(1, 3))
        daos.groups.received(chat, packet(1, 3), part(2, 3))
        daos.groups.received(chat, packet(1, 5), part(1, 2))
        assertEquals(emptyList(), daos.bodies(chat))
        assertEquals(3, daos.here(chat, 1))
    }

    @Test
    fun aNewEpochHasItsOwnCountersAndAnIndexCanBeUsedAgain() = runTest {
        val daos = daos()
        val chat = daos.group(size = 3)
        daos.say(chat, 1, counter = 1, at = 10)
        daos.groups.has(chat, 1, member = 2, mapOf(0 to 1))
        daos.hear(chat, 2, author = 2, counter = 1)

        // 2 goes, somebody else gets the index.
        val next = list(listOf(person(0), person(1), person(2, since = 2, who = 7)), revision = 2, epoch = 2)
        assertTrue(daos.groups.change(chat, next, joined = emptySet(), lines = emptyList(), nowMs = 100))
        assertEquals(mapOf(), daos.groups.seenOfMember(chat, 2, 0))
        assertEquals(
            "1 of 2",
            daos.groupHistory
                .between(chat, MessagePlace.FIRST, MessagePlace.LAST)
                .first { it.sender == null }
                .let { "${it.delivered} of ${it.members}" },
        )
        assertEquals(setOf("P1", "P2"), daos.groups.receipts(chat, id(1)).map { it.nickname }.toSet())
        assertEquals(listOf("P0", "P1", "P2"), daos.groups.peopleOf(chat, 1).map { it.nickname })
        assertEquals(listOf("P0", "P1", "P7"), daos.groups.peopleOf(chat, 2).map { it.nickname })

        assertIs<GroupReceived.Stored>(daos.hear(chat, 3, author = 2, counter = 1, at = 200, epoch = 2))
        daos.say(chat, 4, counter = 1, at = 210, epoch = 2)
        assertEquals("0 of 1", daos.tick(chat), "the new one has not joined")

        assertFalse(daos.groups.change(chat, next, emptySet(), emptyList(), 101), "the same revision")
        assertFalse(
            daos.groups.change(chat, list(listOf(person(0)), revision = 1, epoch = 1), emptySet(), emptyList(), 101),
            "an old one",
        )
        assertFalse(
            daos.groups.change(chat, list(listOf(person(0)), revision = 3, epoch = 2), emptySet(), emptyList(), 101),
            "other people in the same epoch",
        )
        assertEquals(3, daos.groups.peopleNow(chat).size)
        assertTrue(
            daos.groups.change(
                chat,
                list(next.people, revision = 3, epoch = 2, name = "Walk"),
                emptySet(),
                emptyList(),
                102,
            ),
        )
        assertEquals("Walk", daos.groups.header(chat).first()?.name)
        assertEquals(2, daos.groups.epochsWithKeys().size, "a new name is no new epoch")
    }

    @Test
    fun anInvitationWaitsWithItsPacketsAndOpensThem() = runTest {
        val daos = daos()
        val chat = daos.group(membership = GroupState.INVITED, joined = setOf(1))
        assertTrue(daos.groups.keep(chat, packet(1, 1)))
        assertTrue(daos.groups.keep(chat, packet(1, 2)))
        assertFalse(daos.groups.keep(chat, packet(1, 2)))
        assertEquals(0, daos.here(chat, 1), "not opened, so not had")
        assertTrue(daos.groups.join(chat, line(60, GroupMessageKind.JOINED), packet(0, 1)))
        assertFalse(daos.groups.join(chat, line(61, GroupMessageKind.JOINED), packet(0, 2)))
        assertEquals(mapOf(0 to 1L), daos.groups.seenOfAuthor(chat, 1, 0), "what tells the others is ours to repeat")
        daos.groups.keep(chat, packet(1, 3))
        daos.groups.discard(chat, 1, 1, 3)

        val waiting = daos.groups.waiting(chat, 10)
        assertEquals(listOf<Long>(1, 2), waiting.map { it.counter })
        assertContentEquals(byteArrayOf(1, 1), waiting[0].packet)
        for ((n, row) in waiting.withIndex()) assertIs<GroupReceived.Stored>(daos.hear(chat, n, 1, row.counter))
        assertEquals(GroupReceived.Known, daos.hear(chat, 9, 1, 1))
        assertEquals(emptyList(), daos.groups.waiting(chat, 10))
        assertEquals(2, daos.here(chat, 1))
        assertEquals(2, daos.groups.summaries().first().single().unread)
    }

    @Test
    fun beforeJoinTheOldestPacketsGoFirstAndTheirCountersSayNothing() = runTest {
        val daos = daos()
        val chat = daos.group(membership = GroupState.INVITED)
        repeat(GroupDao.MAX_WAITING + 5) { daos.groups.keep(chat, packet(1, it + 1L, at = it.toLong())) }
        assertEquals(GroupDao.MAX_WAITING.toLong(), count("group_packet"))
        assertEquals(0, daos.here(chat, 1), "nothing was opened")
        daos.groups.keep(chat, packet(1, 0xFFFF_FFF0, at = 1))
        daos.groups.sweep(packetsBeforeMs = Long.MAX_VALUE, epochsBeforeMs = 0)
        assertEquals(0 to 0L, daos.here(chat, 1).toInt() to count("group_packet"))
    }

    @Test
    fun theSweepTakesOldPacketsAndGivesUpAGap() = runTest {
        val daos = daos()
        val chat = daos.group()
        daos.hear(chat, 1, author = 1, counter = 1, at = 100)
        daos.hear(chat, 5, author = 1, counter = 5, at = 200)
        daos.hear(chat, 6, author = 1, counter = 6, at = 900)
        daos.hear(chat, 9, author = 1, counter = 9, at = 950)
        assertEquals(1, daos.here(chat, 1))
        assertEquals(emptyList(), daos.groups.sweep(packetsBeforeMs = 200, epochsBeforeMs = 0))
        assertEquals(1, daos.here(chat, 1), "5 still waits for 2 to 4")
        daos.groups.sweep(packetsBeforeMs = 500, epochsBeforeMs = 0)
        assertEquals(6, daos.here(chat, 1))
        assertEquals(listOf<Long>(6, 9), daos.groups.packetsAfter(chat, 1, 1, 0, 10).map { it.counter })
        assertEquals(GroupReceived.Known, daos.hear(chat, 3, author = 1, counter = 3))
        assertEquals(4, daos.bodies(chat).size, "a text outlives its packet")
    }

    @Test
    fun whatAnAuthorCallsOverIsSkippedUpToWhatIsHere() = runTest {
        val daos = daos()
        val chat = daos.group()
        daos.hear(chat, 1, author = 1, counter = 1, at = 100)
        daos.hear(chat, 6, author = 1, counter = 6, at = 200)
        assertEquals(1, daos.groups.firstKept(chat, 1, author = 1))
        assertEquals(null, daos.groups.firstKept(chat, 1, author = 0))
        assertTrue(daos.groups.skipTo(chat, 1, author = 1, counter = 5))
        assertEquals(6, daos.here(chat, 1))
        assertFalse(daos.groups.skipTo(chat, 1, author = 1, counter = 6), "nothing is missing")
        assertFalse(daos.groups.skipTo(chat, 1, author = 0, counter = 50), "not of this phone")
        assertFalse(daos.groups.skipTo(chat, 9, author = 1, counter = 50), "no such epoch")
    }

    @Test
    fun theNinthEpochGoesWhenItIsMade() = runTest {
        val daos = daos()
        val chat = daos.group(size = 2)
        for (n in 2L..9) daos.groups.change(
            chat,
            list(listOf(person(0), person(1)), revision = n, epoch = n),
            emptySet(),
            emptyList(),
            nowMs = n,
        )
        assertEquals(listOf(ClosedEpoch(chat, 1)), daos.groups.closeOld(chat))
        assertEquals((9L downTo 2).toList(), daos.groups.epochsWithKeys().map { it.epoch })
        assertEquals(emptyList(), daos.groups.closeOld(chat))
    }

    @Test
    fun anOldEpochClosesAndItsReceiversStay() = runTest {
        val daos = daos()
        val chat = daos.group(size = 3)
        daos.say(chat, 1, counter = 1, at = 10)
        daos.hear(chat, 2, author = 2, counter = 1)
        daos.groups.has(chat, 1, member = 2, mapOf(0 to 1, 2 to 1))
        daos.groups.change(
            chat,
            list(listOf(person(0), person(1)), revision = 2, epoch = 2),
            emptySet(),
            emptyList(),
            nowMs = 1000,
        )
        daos.groups.change(
            chat,
            list(listOf(person(0), person(1), person(2, since = 3, who = 8)), revision = 3, epoch = 3),
            emptySet(),
            emptyList(),
            nowMs = 2000,
        )

        assertEquals(emptyList(), daos.groups.sweep(packetsBeforeMs = 0, epochsBeforeMs = 1000))
        assertEquals(
            listOf(ClosedEpoch(chat, 1), ClosedEpoch(chat, 2)).toSet(),
            daos.groups.sweep(0, epochsBeforeMs = 3000).toSet(),
        )
        assertEquals(listOf<Long>(3), daos.groups.epochsWithKeys().map { it.epoch })
        assertEquals(GroupReceived.NoEpoch, daos.hear(chat, 3, author = 1, counter = 1))
        assertFalse(daos.groups.sent(chat, listOf(packet(0, 2)), null, 5))
        assertEquals(0, count("group_packet"))
        assertEquals(
            listOf("P1" to false, "P2" to true),
            daos.groups.receipts(chat, id(1)).map { it.nickname to it.delivered },
        )
        assertEquals(2, count("group_epoch"), "2 had no text of ours")

        daos.groups.delete(chat, listOf(id(1)))
        daos.groups.sweep(0, 3000)
        assertEquals(1, count("group_epoch"))
        assertEquals(
            listOf(2L),
            daos.groups.untold(chat).map { it.out_revision },
            "we made the group, and who is out does not know it",
        )
        daos.groups.confirmed(chat, 2, since = 1, revision = 2)
        assertEquals(emptyList(), daos.groups.untold(chat))
        assertEquals(
            0,
            daos.groups.peopleNow(chat).single { it.idx == 2L }.has_revision,
            "the next one with this index",
        )
        daos.groups.sweep(0, 3000)
        assertEquals(3, count("group_member"), "the one who went is forgotten")
        assertEquals(listOf("text 2"), daos.bodies(chat), "and their text is not")
    }

    @Test
    fun theListOfAnOldRevisionIsKnown() = runTest {
        val daos = daos()
        val chat = daos.group(size = 3)
        val second = listOf(person(0), person(2), person(3, since = 2))
        daos.groups.change(chat, list(second, revision = 2, epoch = 2), emptySet(), emptyList(), nowMs = 10)
        daos.groups.change(
            chat,
            list(second, revision = 3, epoch = 2, name = "Walk"),
            emptySet(),
            emptyList(),
            nowMs = 11,
        )
        daos.groups.change(
            chat,
            list(second + person(4, since = 4), revision = 4, epoch = 3),
            emptySet(),
            emptyList(),
            nowMs = 12,
        )
        suspend fun at(revision: Long) = daos.groups.peopleAt(chat, revision).map { it.idx.toInt() }
        assertEquals(
            listOf(listOf(0, 1, 2), listOf(0, 2, 3), listOf(0, 2, 3), listOf(0, 2, 3, 4)),
            (1L..4L).map { at(it) },
        )
        assertEquals(
            listOf(1L to 1L, 2L to 2L, 3L to 4L),
            daos.groups.epochsWithKeys().map { it.epoch to it.revision }.sortedBy { it.first },
        )
        daos.groups.confirmed(chat, 2, since = 1, revision = 3)
        daos.groups.confirmed(chat, 2, since = 1, revision = 1)
        assertEquals(listOf(0L, 3L, 0L, 0L), daos.groups.peopleNow(chat).map { it.has_revision })
    }

    @Test
    fun atMostEightEpochsHaveKeys() = runTest {
        val daos = daos()
        val chat = daos.group(size = 1)
        for (n in 2L..11L) daos.groups.change(
            chat,
            list(listOf(person(0)), revision = n, epoch = n),
            emptySet(),
            emptyList(),
            nowMs = 1000 + n,
        )
        assertEquals(listOf<Long>(1, 2, 3), daos.groups.sweep(0, 0).map { it.epoch }.sorted())
        assertEquals(8, daos.groups.epochsWithKeys().size)
    }

    @Test
    fun whoIsRemovedKeepsWhatIsHereAndWhoLeavesNothing() = runTest {
        val daos = daos()
        val chat = daos.group(size = 3)
        daos.hear(chat, 1, author = 1, counter = 1)
        daos.drafts.keepADraft(chat)
        assertTrue(
            daos.groups.removed(
                chat,
                4,
                line(70, GroupMessageKind.REMOVED, sender = 1, people = listOf(LinePerson(null, null)), at = 90),
                nowMs = 90,
            ),
        )
        assertFalse(daos.groups.removed(chat, 5, line(71, GroupMessageKind.REMOVED, sender = 1), nowMs = 91))
        assertEquals(GroupState.REMOVED, daos.groups.summaries().first().single().membership)
        assertEquals(listOf("text 1", ""), daos.bodies(chat))
        assertEquals(1, daos.groups.sweep(0, epochsBeforeMs = 91).size, "the keys go 72 h later")
        assertEquals(3, daos.groups.members(chat).first().size, "the list can still be shown")

        assertEquals(4, daos.groups.byId(id(200))?.revision)
        daos.groups.leave(chat, GroupAnswerEvent(id(90), ByteArray(8) { 4 }, byteArrayOf(5), 1_000), nowMs = 100)
        assertEquals(1, daos.groups.goneSince(id(200)))
        assertContentEquals(byteArrayOf(5), daos.messages.eventToSend(id(90))?.payload)
        for (table in
            listOf(
                "chat",
                "group_chat",
                "group_epoch",
                "group_member",
                "group_message",
                "group_line_person",
                "group_packet",
                "group_seen",
                "chat_draft",
            )) {
            assertEquals(0, count(table), table)
        }
        assertNull(
            daos.groups.create(
                id(200),
                id(201),
                GroupState.INVITED,
                list(listOf(person(0), person(1)), revision = 5, epoch = 3),
                setOf(1),
                emptyList(),
                110,
            ),
            "asked and answered",
        )
        val again = list(listOf(person(0, since = 6), person(1)), revision = 6, epoch = 4)
        assertNotNull(
            daos.groups.create(id(200), id(201), GroupState.INVITED, again, setOf(1), emptyList(), 120),
            "added anew",
        )
        assertEquals(0, count("group_gone"))
    }

    @Test
    fun onlyTheNewestGroupsLeftAreRemembered() = runTest {
        val daos = daos()
        driver
            .execute(
                null,
                "WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < ${GroupDao.MAX_GONE}) " +
                    "INSERT INTO group_gone(group_id, since, at) SELECT CAST(printf('%016d', i) AS BLOB), 1, i FROM n",
                0,
            )
            .value
        daos.groups.leave(daos.group(), null, nowMs = 10_000)
        assertEquals(GroupDao.MAX_GONE, count("group_gone"))
        assertEquals(1, daos.groups.goneSince(id(200)))
        assertNull(daos.groups.goneSince("0000000000000001".encodeToByteArray()))
        assertEquals(1, daos.groups.goneSince("0000000000000002".encodeToByteArray()))
    }

    private suspend fun com.yet1other.bit.database.chat.ChatDraftDao.keepADraft(chat: Long) =
        driver
            .execute(
                null,
                "INSERT INTO chat_draft(chat_id, body, written_at) VALUES ($chat, 'half', 1)",
                0,
            )
            .value

    @Test
    fun aDeletedTextDoesNotComeBackAndItsPacketStays() = runTest {
        val daos = daos()
        val chat = daos.group()
        daos.hear(chat, 1, author = 1, counter = 1)
        daos.hear(chat, 3, author = 1, counter = 3)
        assertEquals(2, daos.groups.delete(chat, listOf(id(1), id(3), id(99))))
        assertEquals(GroupReceived.Known, daos.hear(chat, 1, author = 1, counter = 1))
        assertEquals(GroupReceived.Known, daos.hear(chat, 3, author = 1, counter = 3))
        assertEquals(emptyList(), daos.bodies(chat))
        assertEquals(2, count("group_packet"), "for the others")
        val other = daos.group(groupId = 210)
        daos.hear(other, 5, author = 1, counter = 1)
        assertEquals(0, daos.groups.delete(chat, listOf(id(5))), "a message of another chat")
    }

    @Test
    fun aBlockedMemberIsHiddenAndStillHad() = runTest {
        val daos = daos()
        val chat = daos.group()
        val peer = fingerprint(1).copyOf(8)
        daos.hear(chat, 1, author = 1, counter = 1, at = 10)
        daos.blocks.block(peer, 50)
        assertEquals(
            listOf("P1"),
            daos.blocks.blocked().first().map { it.nickname },
            "the name of somebody only met here",
        )
        val stored = assertIs<GroupReceived.Stored>(daos.hear(chat, 2, author = 1, counter = 2, at = 60))
        assertTrue(stored.hidden)
        daos.hear(chat, 3, author = 2, counter = 1, at = 40)

        val row = daos.groups.summaries().first().single()
        assertEquals("text 3" to 1L, row.last_body to row.unread)
        assertEquals(40, row.last_activity, "it does not move the chat")
        assertEquals(listOf("text 3"), daos.bodies(chat))
        assertNull(daos.groupHistory.placeOf(chat, id(1)))
        assertEquals(1, daos.groupHistory.before(chat, MessagePlace.LAST, 10).size)
        assertEquals(1, daos.groupHistory.after(chat, MessagePlace.FIRST, 10).size)
        assertEquals(1, daos.groupHistory.unreadAfter(chat, MessagePlace.FIRST))
        assertContentEquals(id(3), daos.groupHistory.firstUnread(chat)?.messageId)
        assertEquals(listOf("text 3"), daos.groupHistory.textsAfter(chat, MessagePlace.FIRST, 10).map { it.body })
        assertEquals(2, daos.here(chat, 1), "had, for the others")
        assertEquals(2, daos.groups.packetsAfter(chat, 1, 1, 0, 10).size)

        daos.blocks.unblock(peer)
        assertEquals(listOf("text 1", "text 3", "text 2"), daos.bodies(chat))
        assertEquals(2, daos.groups.summaries().first().single().unread, "what came while blocked is not new")
    }

    @Test
    fun readingALateTextAndTheOrder() = runTest {
        val daos = daos()
        val chat = daos.group()
        daos.hear(chat, 2, author = 1, counter = 2, at = 50)
        // Its clock says it was written after the next one: it stands before nothing it wrote earlier.
        daos.groups.received(chat, packet(1, 3), GroupContent.Text(text(3, 3, 1, at = 20)))
        // A clock ahead never stands after now.
        daos.groups.received(chat, packet(2, 1), GroupContent.Text(text(4, 1, 2, at = 99_999, received = 60)))
        daos.say(chat, 5, 1, at = 55)
        assertEquals(listOf("text 2", "text 3", "text 5", "text 4"), daos.bodies(chat))
        daos.groupHistory.markRead(chat, id(3))
        assertEquals(1, daos.groups.summaries().first().single().unread)
        daos.groupHistory.markRead(chat, id(77))
        daos.groupHistory.markRead(chat, id(4))
        assertNull(daos.groupHistory.firstUnread(chat))
    }

    @Test
    fun theFlagsOfTheChatWorkAndANewTextBringsItBack() = runTest {
        val daos = daos()
        val chat = daos.group()
        suspend fun flags() = daos.groups.summaries().first().single().let { Triple(it.pinned, it.archived, it.muted) }
        daos.chats.setPinned(listOf(chat), true)
        assertEquals(Triple(1L, 0L, 0L), flags())
        daos.chats.setArchived(listOf(chat), true)
        assertEquals(Triple(0L, 1L, 0L), flags())
        daos.hear(chat, 1, author = 1, counter = 1)
        assertEquals(Triple(0L, 0L, 0L), flags())
        daos.chats.setMuted(listOf(chat), true)
        daos.chats.setArchived(listOf(chat), true)
        daos.hear(chat, 2, author = 1, counter = 2)
        assertEquals(Triple(0L, 1L, 1L), flags(), "muted stays archived")
        daos.say(chat, 3, 1, at = 99)
        assertEquals(Triple(0L, 0L, 1L), flags())
    }

    @Test
    fun aMemberIsNoStrangerToSweepAndAFormerOneIs() = runTest {
        val daos = daos()
        val chat = daos.group(size = 2)
        val peer = fingerprint(1).copyOf(8)
        daos.chats.ensurePrivateChat(peer, 1)
        assertEquals(0, daos.peers.deleteUntouched(seenBeforeMs = 100) { false })
        daos.groups.change(chat, list(listOf(person(0)), revision = 2, epoch = 2), emptySet(), emptyList(), 5)
        assertEquals(1, daos.peers.deleteUntouched(seenBeforeMs = 100) { false })
        assertTrue(daos.groups.isGroup(chat))
    }

    /**
     * Not a bound on this machine's speed: it says what grows with the size, and stops a query that reads the whole
     * chat.
     */
    @Test
    fun aFullGroupStaysQuick() = runTest {
        val daos = daos()
        val people = 50
        val chat = daos.group(size = people)
        val texts = 20_000
        driver.execute(null, "BEGIN", 0)
        for (n in 0 until texts) {
            val sender =
                if (n % people == 0) "NULL"
                else "X'${fingerprint(n % people).copyOf(16).joinToString("") { "%02x".format(it) }}'"
            driver.execute(
                null,
                "INSERT INTO group_message(message_id, chat_id, sender, epoch, counter, sent_at, sort_key, kind, body, status) " +
                    "VALUES (randomblob(16), $chat, $sender, 1, ${n / people + 1}, $n, $n, 'TEXT', 'text $n', '${if (n % people == 0) "SENT" else "RECEIVED"}')",
                0,
            )
        }
        driver.execute(null, "COMMIT", 0)
        for (member in 1 until people) daos.groups.has(
            chat,
            1,
            member,
            (0 until people).associateWith { 100L + member },
        )

        val list = measureTime { repeat(20) { daos.groups.summaries().first() } } / 20
        val end = daos.groupHistory.before(chat, MessagePlace.LAST, 200)
        val window = measureTime { repeat(20) { daos.groupHistory.between(chat, end.last(), end.first()) } } / 20
        val have =
            measureTime {
                repeat(20) { n -> daos.groups.has(chat, 1, 1, (0 until people).associateWith { 1000L + n }) }
            } / 20
        val epoch = measureTime {
            val changed = (0 until people - 1).map { person(it) }
            assertTrue(
                daos.groups.change(chat, list(changed, revision = 2, epoch = 2), emptySet(), emptyList(), 5 * hour),
            )
        }
        println(
            "50 members, $texts texts: list $list, window of 200 $window, what a member has $have, new epoch $epoch",
        )
        assertTrue(list.inWholeMilliseconds < 50, "list $list")
        assertTrue(window.inWholeMilliseconds < 200, "window $window")
        assertTrue(have.inWholeMilliseconds < 50, "have $have")
        assertTrue(epoch.inWholeMilliseconds < 200, "epoch $epoch")
    }

    @Test
    fun onlyTextsOfWhichNothingAndNothingAfterThemWasTriedCanBeWithdrawn() = runTest {
        val daos = daos()
        val chat = daos.group()
        for (n in 1..4) daos.say(chat, n, counter = n.toLong(), at = n.toLong())
        assertEquals(listOf<Long>(1, 2, 3, 4), daos.groups.untriedTexts(chat, 1).map { it.counter })
        daos.groups.tried(chat, 1, 2)
        assertEquals(
            listOf<Long>(3, 4),
            daos.groups.untriedTexts(chat, 1).map { it.counter },
            "1 is before one that may be out",
        )

        // 3 goes, 4 becomes 5 and names 3 and 4; its answer follows it.
        daos.groups.sent(chat, listOf(packet(0, 5, 5)), NewGroupText(id(5), null, null, 5, "text 5", id(4), 5, null), 5)
        val again = listOf(packet(0, 6, first = 3), packet(0, 7))
        val names = listOf(Renumbered(id(4), id(6), 6), Renumbered(id(5), id(7), 7))
        assertEquals(1, daos.groups.delete(chat, listOf(id(3)), listOf(Withdrawn(1, 0, from = 3, again, names))))
        assertEquals(listOf("text 1", "text 2", "text 4", "text 5"), daos.bodies(chat))
        assertEquals(listOf<Long>(1, 2, 6, 7), daos.groups.packetsAfter(chat, 1, 0, 0, 9).map { it.counter })
        assertEquals(7, daos.here(chat, author = 0))
        assertEquals("text 4", daos.groupHistory.between(chat, MessagePlace.FIRST, MessagePlace.LAST).last().reply_body)

        // The last ones: the epoch says from where on, until the next own packet.
        daos.groups.delete(chat, listOf(id(7)), listOf(Withdrawn(1, 0, from = 7, emptyList(), emptyList())))
        assertEquals(7, daos.groups.epochsWithKeys().single().skip_from)
        assertEquals(7, daos.here(chat, author = 0), "a counter is never used again")
        daos.say(chat, 8, counter = 8, at = 8)
        assertNull(daos.groups.epochsWithKeys().single().skip_from)
    }

    @Test
    fun decliningAfterARemovalGoesBackToIt() = runTest {
        val daos = daos()
        val chat = daos.group()
        daos.hear(chat, 1, author = 1, counter = 1)
        daos.groups.removed(
            chat,
            2,
            line(50, GroupMessageKind.REMOVED, sender = 1, people = listOf(LinePerson(null, null)), at = 20),
            20,
        )
        assertNull(daos.groups.goBack(chat, 2, null, 21), "nothing is asked")
        val question = line(51, GroupMessageKind.INVITED, sender = 1, people = listOf(LinePerson(null, null)), at = 30)
        val anew = list(listOf(person(0, since = 3), person(1), person(2)), revision = 3, epoch = 2)
        assertTrue(daos.groups.change(chat, anew, emptySet(), listOf(question), 30, GroupState.INVITED))
        assertTrue(daos.groups.keep(chat, packet(1, 1, 31, epoch = 2)))
        // A newer list before the answer: the question is still the first one.
        assertTrue(
            daos.groups.change(
                chat,
                list(listOf(person(0, since = 3), person(1)), revision = 4, epoch = 3),
                emptySet(),
                emptyList(),
                32,
            ),
        )

        val closed =
            assertNotNull(daos.groups.goBack(chat, 4, GroupAnswerEvent(id(9), ByteArray(8), byteArrayOf(1), 99), 40))
        assertEquals(setOf(2L, 3L), closed.map { it.epoch }.toSet())
        val row = assertNotNull(daos.groups.group(chat).first())
        assertEquals(GroupState.REMOVED to 4L, row.membership to row.revision)
        assertEquals(listOf("text 1", ""), daos.bodies(chat))
        assertEquals(3, daos.groups.goneSince(id(200)))
        assertEquals(listOf(1L), daos.groups.epochsWithKeys().map { it.epoch })
        assertEquals(emptyList(), daos.groups.waiting(chat, 9))
        assertEquals(1, count("outbox"))

        // Added once more, it is asked again.
        assertTrue(
            daos.groups.change(
                chat,
                list(listOf(person(0, since = 5), person(1)), revision = 5, epoch = 4),
                emptySet(),
                listOf(line(52, GroupMessageKind.INVITED, sender = 1, people = listOf(LinePerson(null, null)))),
                50,
                GroupState.INVITED,
            ),
        )
        assertNull(daos.groups.goneSince(id(200)))
        val first =
            assertNotNull(
                daos.groups.create(
                    id(210),
                    id(201),
                    GroupState.INVITED,
                    list(listOf(person(0), person(1)), me = 1),
                    emptySet(),
                    emptyList(),
                    60,
                ),
            )
        assertNull(daos.groups.goBack(first, 1, null, 61), "never in it")
    }

    /** Index 2 left, the creator heard of it by another way, and somebody else has the index when the packet comes. */
    @Test
    fun aLateLeftOrJoinedIsNotOfTheNextHolderOfTheIndex() = runTest {
        val daos = daos()
        val chat = daos.group(joined = setOf(0, 1))
        assertTrue(
            daos.groups.change(
                chat,
                list(listOf(person(0), person(1), person(2, since = 2, who = 7)), revision = 2, epoch = 2),
                emptySet(),
                emptyList(),
                20,
            ),
        )
        daos.groups.received(chat, packet(2, 1), GroupContent.Joined(line(70, GroupMessageKind.JOINED, sender = 2)))
        daos.groups.received(chat, packet(2, 2), GroupContent.Left(line(71, GroupMessageKind.LEFT, sender = 2)))
        val now = daos.groups.peopleNow(chat).single { it.idx == 2L }
        assertEquals(null to null, now.joined_epoch to now.left_epoch)
        // Their own word counts.
        daos.groups.received(
            chat,
            packet(2, 1, epoch = 2),
            GroupContent.Joined(line(72, GroupMessageKind.JOINED, sender = 7)),
        )
        assertEquals(2, daos.groups.peopleNow(chat).single { it.idx == 2L }.joined_epoch)
    }

    /** Every member knows the ids of the next texts, and a Live message can have any. */
    @Test
    fun aLiveMessageWithTheIdOfATextDoesNotHideIt() = runTest {
        val daos = daos()
        val chat = daos.group()
        daos.live.ensureChat(1)
        assertTrue(
            daos.live.insert(
                NewLiveEntry(id(1), fingerprint(2).copyOf(16), "P2", LiveKind.TEXT, "first", null, 5, 5),
                5,
            ),
        )
        assertIs<GroupReceived.Stored>(daos.hear(chat, 1, author = 1, counter = 1))
        assertEquals(listOf("text 1"), daos.bodies(chat))
    }

    @Test
    fun aSharedGroupIsOneThisPhoneIsInWithTheOtherOneInTheList() = runTest {
        val daos = daos()
        suspend fun shares(who: Int) = daos.groups.sharesGroupWith(fingerprint(who).copyOf(8))
        daos.group(size = 3, groupId = 205, membership = GroupState.INVITED)
        assertFalse(shares(1), "an open question of this phone")
        val chat = daos.group(size = 4, joined = setOf(0, 1))
        assertEquals(listOf(true, true, true, false), listOf(1, 2, 3, 9).map { shares(it) }, "3 was only asked")
        daos.groups.received(chat, packet(1, 1), GroupContent.Left(line(70, GroupMessageKind.LEFT, sender = 1)))
        assertFalse(shares(1), "left")
        assertTrue(
            daos.groups.change(
                chat,
                list(listOf(person(0), person(1), person(3)), revision = 2, epoch = 2),
                emptySet(),
                emptyList(),
                20,
            ),
        )
        assertEquals(listOf(false, true), listOf(2, 3).map { shares(it) }, "taken out")
        daos.groups.removed(chat, 3, line(71, GroupMessageKind.REMOVED, sender = 1), 30)
        assertFalse(shares(3), "this phone is out")
    }

    /** Three own texts whose packets are gone: index 1 had the first, index 2 none, index 3 was only asked. */
    @Test
    fun whatIsLostForAMemberIsNeverDelivered() = runTest {
        val daos = daos()
        val chat = daos.group(size = 4, joined = setOf(0, 1, 2))
        for (n in 1..3) daos.say(chat, n, counter = n.toLong(), at = 10L * n)
        daos.groups.has(chat, 1, member = 1, mapOf(0 to 1L))
        daos.groups.lose(chat, 1, counter = 2, member = 1)
        assertEquals(1, count("group_lost"), "only this member")
        repeat(2) { daos.groups.lose(chat, 1, counter = 2) }
        assertEquals(2, count("group_lost"), "once for each who joined")
        for (member in 1..2) daos.groups.has(chat, 1, member, mapOf(0 to 3L))
        suspend fun ticks() =
            daos.groupHistory.between(chat, MessagePlace.FIRST, MessagePlace.LAST).map {
                "${it.delivered} of ${it.members}"
            }
        assertEquals(listOf("1 of 2", "0 of 2", "2 of 2"), ticks())
        for ((n, delivered) in listOf(1 to 1, 2 to 0, 3 to 2)) assertEquals(
            delivered,
            daos.groups.receipts(chat, id(n)).count { it.delivered },
            "text $n",
        )
        assertEquals(
            "2 of 2",
            daos.groups.summaries().first().single().let { "${it.last_delivered} of ${it.last_members}" },
        )
        // A later one: only what is new to it.
        daos.groups.lose(chat, 1, counter = 3)
        assertEquals(2, count("group_lost"), "they have it")
        daos.groups.lose(chat, 9, counter = 3)
        // They stay as long as the texts are counted, then they go with the epoch.
        assertTrue(
            daos.groups.change(
                chat,
                list((0 until 4).map { person(it) }, revision = 2, epoch = 2),
                emptySet(),
                emptyList(),
                100,
            ),
        )
        daos.groups.sweep(packetsBeforeMs = 200, epochsBeforeMs = 200)
        assertEquals(listOf("1 of 2", "0 of 2", "2 of 2"), ticks())
        daos.groups.delete(chat, listOf(id(1), id(2), id(3)))
        daos.groups.sweep(packetsBeforeMs = 200, epochsBeforeMs = 200)
        assertEquals(0, count("group_lost"))
    }

    /** One part of a long text is enough. */
    @Test
    fun aLongTextWithALostPartIsNotDelivered() = runTest {
        val daos = daos()
        val chat = daos.group(size = 2)
        daos.groups.sent(chat, (1L..3L).map { packet(0, it) }, text(1, 1, null, 10, parts = 3), 10)
        daos.groups.has(chat, 1, member = 1, mapOf(0 to 2L))
        daos.groups.lose(chat, 1, counter = 3)
        daos.groups.has(chat, 1, member = 1, mapOf(0 to 3L))
        assertEquals("0 of 1", daos.tick(chat))
    }

    /** A photo, a file or another line needs no new table: the list of kinds is [GroupMessageKind], not a CHECK. */
    @Test
    fun aKindAndAStatusOfLaterFitIntoTheTable() = runTest {
        val daos = daos()
        val chat = daos.group()
        val before = daos.groupHistory.between(chat, MessagePlace.FIRST, MessagePlace.LAST).size
        fun insert(n: Int, sender: String, unread: Int) =
            driver.execute(
                null,
                "INSERT INTO group_message(message_id, chat_id, sender, epoch, counter, sent_at, sort_key, kind, body, status, unread) " +
                    "VALUES (zeroblob(15) || X'0$n', $chat, $sender, 1, $n, 1, 1, 'PHOTO', '', 'FAILED', $unread)",
                0,
            )
        insert(1, "zeroblob(16)", unread = 1)
        insert(2, "NULL", unread = 0)
        assertEquals(before + 2, daos.groupHistory.between(chat, MessagePlace.FIRST, MessagePlace.LAST).size)
        assertTrue(runCatching { insert(3, "NULL", unread = 1) }.isFailure, "an own message is never unread")
    }

    /** Index 1 lacks everything, index 2 had the 50th of a hundred texts. */
    @Test
    fun aHundredStepsOfTheFloorAreOneRow() = runTest {
        val daos = daos()
        val chat = daos.group(size = 3)
        for (n in 1..100) daos.say(chat, n, counter = n.toLong(), at = 10L * n)
        for (n in 1L..100L) {
            daos.groups.lose(chat, 1, counter = n)
            if (n == 49L) daos.groups.has(chat, 1, member = 2, mapOf(0 to 50L))
        }
        assertEquals(1, count("group_lost WHERE member = 1"))
        assertEquals(2, count("group_lost WHERE member = 2"), "a gap between")
        for (member in 1..2) daos.groups.has(chat, 1, member, mapOf(0 to 100L))
        val delivered =
            daos.groupHistory
                .between(chat, MessagePlace.FIRST, MessagePlace.LAST)
                .withIndex()
                .filter { it.value.delivered > 0 }
                .map { it.index + 1 }
        assertEquals(listOf(50), delivered)
    }
}
