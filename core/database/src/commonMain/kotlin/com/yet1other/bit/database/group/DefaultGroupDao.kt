package com.yet1other.bit.database.group

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.Group_epoch
import com.yet1other.bit.database.block.isBlocked
import com.yet1other.bit.database.group.model.ClosedEpoch
import com.yet1other.bit.database.group.model.GroupAnswerEvent
import com.yet1other.bit.database.group.model.GroupContent
import com.yet1other.bit.database.group.model.GroupListRow
import com.yet1other.bit.database.group.model.GroupMessageStatus
import com.yet1other.bit.database.group.model.GroupPerson
import com.yet1other.bit.database.group.model.GroupReceived
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.database.group.model.NewGroupLine
import com.yet1other.bit.database.group.model.NewGroupPacket
import com.yet1other.bit.database.group.model.NewGroupText
import com.yet1other.bit.database.group.model.Withdrawn
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.withContext

@Inject
internal class DefaultGroupDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : GroupDao {

    private val rows
        get() = database.groupQueries

    private val chats
        get() = database.chatQueries

    override fun summaries() = rows.groupSummaries().asFlow().mapToList(dispatchers.io)

    override fun header(chatId: Long) = rows.groupHeader(chatId).asFlow().mapToOneOrNull(dispatchers.io)

    override fun others() = rows.otherMembers().asFlow().mapToList(dispatchers.io)

    override fun candidates() = rows.candidates().asFlow().mapToList(dispatchers.io)

    override fun members(chatId: Long) = rows.membersShown(chatId).asFlow().mapToList(dispatchers.io)

    override suspend fun sharesGroupWith(peerId: ByteArray) = io { rows.sharesGroupWith(peerId).awaitAsOne() }

    override fun group(chatId: Long) = rows.groupOf(chatId).asFlow().mapToOneOrNull(dispatchers.io)

    override suspend fun isGroup(chatId: Long) = io { rows.isGroup(chatId).awaitAsOne() }

    override suspend fun groups() = io { rows.allGroups().awaitAsList() }

    override suspend fun byId(groupId: ByteArray) = io { rows.groupById(groupId).awaitAsOneOrNull() }

    override suspend fun epochsWithKeys() = io { rows.epochsWithKeys().awaitAsList() }

    override suspend fun peopleWithKeys(peers: Collection<ByteArray>) = io { rows.peopleWithKeys(peers).awaitAsList() }

    override suspend fun peopleOf(chatId: Long, epoch: Long) = io { rows.membersOfEpoch(chatId, epoch).awaitAsList() }

    override suspend fun everybody(chatId: Long) = io { rows.allMembers(chatId).awaitAsList() }

    override suspend fun peopleNow(chatId: Long) = io { rows.membersNow(chatId).awaitAsList() }

    override suspend fun create(
        groupId: ByteArray,
        nonce: ByteArray,
        membership: String,
        list: GroupListRow,
        joined: Set<Int>,
        lines: List<NewGroupLine>,
        nowMs: Long,
    ): Long? = write {
        if (rows.groupById(groupId).awaitAsOneOrNull() != null) return@write null
        // A block made a moment ago counts.
        if (membership == GroupState.INVITED && isOfBlocked(list)) return@write null
        val since = list.people.first { it.index == list.me }.since
        if (rows.goneSince(groupId).awaitAsOneOrNull() == since) return@write null
        rows.forgetGone(groupId)
        rows.insertGroupChatRow(nowMs)
        val chatId = rows.lastChatId().awaitAsOne()
        rows.insertGroup(
            chatId,
            groupId,
            nonce,
            membership,
            list.name,
            list.avatar.toLong(),
            list.revision,
            list.epoch,
            list.listHash,
            list.keyCheck,
            if (membership == GroupState.INVITED) 1 else 0,
        )
        rows.insertEpoch(chatId, list.epoch, list.me.toLong(), list.revision, nowMs)
        list.people.forEach { insert(chatId, it, list.epoch) }
        joined.forEach { rows.setJoined(list.epoch, 0, chatId, it.toLong()) }
        lines.forEach { insert(chatId, it, list.epoch, 0) }
        chatId
    }

    override suspend fun change(
        chatId: Long,
        list: GroupListRow,
        joined: Set<Int>,
        lines: List<NewGroupLine>,
        nowMs: Long,
        membership: String?,
    ): Boolean = write {
        val group = rows.groupOf(chatId).awaitAsOneOrNull() ?: return@write false
        if (list.revision <= group.revision || list.epoch < group.epoch) return@write false
        // Out, also since a moment ago: only being asked anew brings a list, and nobody blocked asks.
        if (
            group.membership == GroupState.REMOVED && membership == null ||
                group.membership != GroupState.MEMBER && isOfBlocked(list)
        )
            return@write false
        val last = ownCounter(chatId, group.epoch)
        val before = rows.membersNow(chatId).awaitAsList()
        val stay = list.people.mapTo(HashSet()) { it.index.toLong() to it.since }
        val known = before.mapTo(HashSet()) { it.idx to it.since }
        // The list of an epoch never changes (ADR-061), so another list is of a later one.
        if (list.epoch == group.epoch && stay != known) return@write false
        for (gone in before) if ((gone.idx to gone.since) !in stay)
            rows.endMember(
                epoch_to = group.epoch,
                out_revision = list.revision,
                chat_id = chatId,
                idx = gone.idx,
                since = gone.since,
            )
        for (person in list.people) if ((person.index.toLong() to person.since) !in known)
            insert(chatId, person, list.epoch)
        if (list.epoch > group.epoch) {
            rows.insertEpoch(chatId, list.epoch, list.me.toLong(), list.revision, nowMs)
            rows.replaceEpochs(at = nowMs, chat_id = chatId, epoch = list.epoch)
        }
        rows.setList(list.name, list.avatar.toLong(), list.revision, list.epoch, list.listHash, list.keyCheck, chatId)
        when (membership) {
            null -> Unit
            GroupState.INVITED -> {
                rows.askAgain(epoch = list.epoch, chat_id = chatId)
                rows.forgetGone(group.group_id)
            }
            else -> rows.setMembership(membership, chatId)
        }
        // Heard only now: a text sent before this did not go to them.
        joined.forEach { rows.listSaysJoined(group.epoch, last, chatId, it.toLong()) }
        lines.forEach { insert(chatId, it, group.epoch, last) }
        if (membership == GroupState.INVITED) chats.touchChat(nowMs, chatId)
        true
    }

    override suspend fun called(chatId: Long, line: NewGroupLine): Boolean = write {
        val group = rows.groupOf(chatId).awaitAsOneOrNull() ?: return@write false
        if (group.membership != GroupState.MEMBER) return@write false
        insert(chatId, line, group.epoch, ownCounter(chatId, group.epoch))
        true
    }

    override suspend fun removed(chatId: Long, revision: Long, line: NewGroupLine, nowMs: Long): Boolean = write {
        val group = rows.groupOf(chatId).awaitAsOneOrNull() ?: return@write false
        if (group.membership == GroupState.REMOVED) return@write false
        rows.setMembership(GroupState.REMOVED, chatId)
        rows.setRevision(revision, chatId)
        rows.replaceEpochs(at = nowMs, chat_id = chatId, epoch = group.epoch + 1)
        insert(chatId, line, group.epoch, ownCounter(chatId, group.epoch))
        chats.touchChat(nowMs, chatId)
        true
    }

    override suspend fun join(chatId: Long, line: NewGroupLine, packet: NewGroupPacket): Boolean = write {
        val group =
            rows.groupOf(chatId).awaitAsOneOrNull()?.takeIf { it.membership == GroupState.INVITED }
                ?: return@write false
        val me = rows.epochsOf(chatId).awaitAsList().first { it.epoch == group.epoch }.me
        check(packet.epoch == group.epoch && packet.author.toLong() == me)
        rows.setMembership(GroupState.MEMBER, chatId)
        rows.setJoined(group.epoch, 0, chatId, me)
        insert(chatId, line, group.epoch, 0)
        insert(chatId, packet, opened = true, part = null)
        raise(chatId, group.epoch, packet.author, packet.author, packet.counter)
        true
    }

    override suspend fun leave(chatId: Long, answer: GroupAnswerEvent?, nowMs: Long, membership: String?): Boolean =
        write {
            database.leaveGroup(chatId, answer, nowMs, membership)
        }

    override suspend fun goBack(
        chatId: Long,
        revision: Long,
        answer: GroupAnswerEvent?,
        nowMs: Long,
    ): List<ClosedEpoch>? = write { database.backFromInvitation(chatId, revision, answer, nowMs) }

    override suspend fun goneSince(groupId: ByteArray) = io { rows.goneSince(groupId).awaitAsOneOrNull() }

    override suspend fun openInvitations() = io {
        rows.openInvitations().awaitAsList().associate { it.chat_id to it.creator }
    }

    override suspend fun confirmed(chatId: Long, index: Int, since: Long, revision: Long) = io {
        rows.setHasRevision(revision = revision, chat_id = chatId, idx = index.toLong(), since = since)
        Unit
    }

    override suspend fun peopleAt(chatId: Long, revision: Long) = io {
        rows.membersAtRevision(chatId, revision).awaitAsList()
    }

    override suspend fun untold(chatId: Long) = io { rows.untoldMembers(chatId).awaitAsList() }

    override suspend fun sent(chatId: Long, packets: List<NewGroupPacket>, text: NewGroupText?, nowMs: Long): Boolean =
        write {
            val epoch = packets.first().epoch
            if ((epochOf(chatId, epoch) ?: return@write false).skip_from != null) rows.setSkipFrom(null, chatId, epoch)
            for (packet in packets) {
                insert(chatId, packet, opened = true, part = null)
                raise(chatId, epoch, packet.author, packet.author, packet.counter)
            }
            if (text != null) {
                insert(chatId, epoch, text, sortKey = text.sentAtMs, unread = false)
                chats.touchChat(text.sentAtMs, chatId)
                chats.unarchiveForOwnMessage(chatId)
            }
            trim(chatId, GroupDao.MAX_PACKETS)
            true
        }

    override suspend fun markSent(chatId: Long, epoch: Long, counter: Long) = io {
        rows.queuedAt(chatId, epoch, counter).awaitAsOneOrNull()?.let { rows.markSent(it) }
        Unit
    }

    override suspend fun received(chatId: Long, packet: NewGroupPacket, content: GroupContent): GroupReceived = write {
        val epoch = epochOf(chatId, packet.epoch) ?: return@write GroupReceived.NoEpoch
        val author = packet.author.toLong()
        val here = rows.seenBy(chatId, packet.epoch, author, epoch.me).awaitAsOneOrNull() ?: 0
        val part = content as? GroupContent.Part
        if (packet.counter <= here) return@write GroupReceived.Known
        if (rows.hasPacket(chatId, packet.epoch, author, packet.counter).awaitAsOne()) {
            val opened =
                rows.openWaiting(
                    packet.first,
                    part?.index?.toLong(),
                    part?.count?.toLong(),
                    part?.body,
                    chatId,
                    packet.epoch,
                    author,
                    packet.counter,
                )
            if (opened == 0L) return@write GroupReceived.Known
        } else {
            insert(chatId, packet, opened = true, part)
        }
        val upTo = extend(chatId, epoch, author, here)
        val ownLast = ownCounter(chatId, packet.epoch)
        val text =
            when (content) {
                is GroupContent.Text -> content.text
                is GroupContent.Part -> joinParts(chatId, packet, content)
                is GroupContent.Joined -> {
                    if (rows.setJoined(packet.epoch, ownLast, chatId, author) > 0)
                        insert(chatId, content.line, packet.epoch, packet.counter)
                    null
                }
                is GroupContent.Left -> {
                    if (rows.setLeft(packet.epoch, ownLast, chatId, author) > 0)
                        insert(chatId, content.line, packet.epoch, packet.counter)
                    null
                }
                GroupContent.Nothing -> null
            }
        val hidden = text?.sender?.let { database.isBlocked(it.copyOf(PEER_ID_SIZE)) } == true
        val stored = text != null && incoming(chatId, packet.epoch, text, hidden)
        GroupReceived.Stored(upTo, text.takeIf { stored }, hidden, trimmed = trim(chatId, GroupDao.MAX_PACKETS))
    }

    private suspend fun joinParts(chatId: Long, packet: NewGroupPacket, part: GroupContent.Part): NewGroupText? {
        val from = packet.counter - part.index
        val to = from + part.count - 1
        val parts = rows.partsOf(chatId, packet.epoch, packet.author.toLong(), from, to).awaitAsList()
        if (parts.size != part.count) return null
        rows.clearParts(chatId, packet.epoch, packet.author.toLong(), from, to)
        val inOrder =
            parts.withIndex().all { (i, row) -> row.part == i.toLong() && row.part_count == part.count.toLong() }
        return if (inOrder) part.whole(parts.map { checkNotNull(it.part_body) }) else null
    }

    /** False when it is here. */
    private suspend fun incoming(chatId: Long, epoch: Long, text: NewGroupText, hidden: Boolean): Boolean {
        if (rows.hasMessage(text.messageId).awaitAsOne()) return false
        val before =
            text.sender?.let { rows.sortKeyBefore(chatId, it, epoch, text.counter).awaitAsOneOrNull()?.max_key }
        // §6.3: never after now, whatever its author's clock says, and not before what the same author wrote earlier.
        val sortKey = maxOf(minOf(text.sentAtMs, text.receivedAtMs ?: text.sentAtMs), before ?: Long.MIN_VALUE)
        insert(chatId, epoch, text, sortKey, unread = !hidden)
        if (!hidden) {
            chats.touchChat(sortKey, chatId)
            chats.unarchiveForPeerMessage(chatId)
        }
        return true
    }

    override suspend fun keep(chatId: Long, packet: NewGroupPacket): Boolean = write {
        val epoch = epochOf(chatId, packet.epoch) ?: return@write false
        val author = packet.author.toLong()
        val here = rows.seenBy(chatId, packet.epoch, author, epoch.me).awaitAsOneOrNull() ?: 0
        if (packet.counter <= here || rows.hasPacket(chatId, packet.epoch, author, packet.counter).awaitAsOne())
            return@write false
        insert(chatId, packet, opened = false, part = null)
        trim(chatId, GroupDao.MAX_WAITING)
        true
    }

    override suspend fun waiting(chatId: Long, count: Int) = io {
        rows.waitingPackets(chatId, count.toLong()).awaitAsList()
    }

    override suspend fun discard(chatId: Long, epoch: Long, author: Int, counter: Long) = io {
        rows.deletePacket(chatId, epoch, author.toLong(), counter)
        Unit
    }

    override suspend fun has(chatId: Long, epoch: Long, member: Int, counters: Map<Int, Long>): Boolean = write {
        if (epochOf(chatId, epoch) == null) return@write false
        val known =
            rows.seenOfMember(chatId, epoch, member.toLong()).awaitAsList().associate { it.author to it.counter }
        // Asked first: an UPDATE of no row still makes every list of chats read again.
        val news = counters.filter { (author, counter) -> counter > (known[author.toLong()] ?: 0) }
        news.forEach { (author, counter) -> raise(chatId, epoch, author, member, counter) }
        news.isNotEmpty()
    }

    override suspend fun seenOfMember(chatId: Long, epoch: Long, member: Int) = io {
        rows.seenOfMember(chatId, epoch, member.toLong()).awaitAsList().associate { it.author.toInt() to it.counter }
    }

    override suspend fun seenOfAuthor(chatId: Long, epoch: Long, author: Int) = io {
        rows.seenOfAuthor(chatId, epoch, author.toLong()).awaitAsList().associate { it.member.toInt() to it.counter }
    }

    override suspend fun packetsAfter(chatId: Long, epoch: Long, author: Int, counter: Long, count: Int) = io {
        rows.packetsAfter(chatId, epoch, author.toLong(), counter, count.toLong()).awaitAsList()
    }

    override suspend fun firstKept(chatId: Long, epoch: Long, author: Int) = io {
        rows.firstKept(chatId, epoch, author.toLong()).awaitAsOneOrNull()
    }

    override suspend fun skipTo(chatId: Long, epoch: Long, author: Int, counter: Long): Boolean = write {
        val row = epochOf(chatId, epoch)?.takeIf { it.me != author.toLong() } ?: return@write false
        val here = rows.seenBy(chatId, epoch, author.toLong(), row.me).awaitAsOneOrNull() ?: 0
        if (counter <= here) return@write false
        extend(chatId, row, author.toLong(), counter)
        true
    }

    override suspend fun lose(chatId: Long, epoch: Long, counter: Long, member: Int?) = write {
        val me = epochOf(chatId, epoch)?.me ?: return@write
        val seen = rows.seenOfAuthor(chatId, epoch, me).awaitAsList().associate { it.member to it.counter }
        for (person in rows.membersOfEpoch(chatId, epoch).awaitAsList()) {
            if (person.idx == me || person.joined_epoch == null || member != null && person.idx != member.toLong())
                continue
            val lost = rows.lostUpTo(chatId, epoch, person.idx).awaitAsOne()
            val had = seen[person.idx] ?: 0
            when {
                maxOf(had, lost) >= counter -> Unit
                lost > 0 && lost >= had ->
                    rows.extendLost(last = counter, chat_id = chatId, epoch = epoch, member = person.idx, before = lost)
                else -> rows.insertLost(chatId, epoch, person.idx, had + 1, counter)
            }
        }
    }

    override suspend fun stateCounter(chatId: Long, epoch: Long, counter: Long) = io {
        rows.setStateCounter(counter, chatId, epoch)
        Unit
    }

    override suspend fun details(chatId: Long, messageId: ByteArray) = io {
        rows.groupDetails(chatId, messageId).awaitAsOneOrNull()
    }

    override suspend fun receipts(chatId: Long, messageId: ByteArray) = io {
        rows.receiptsOf(chatId, messageId).awaitAsList()
    }

    override suspend fun tried(chatId: Long, epoch: Long, counter: Long) = write {
        val me = epochOf(chatId, epoch)?.me ?: return@write
        rows.markTried(chatId, epoch, me, counter)
        Unit
    }

    override suspend fun untriedTexts(chatId: Long, epoch: Long) = io { rows.untriedTexts(chatId, epoch).awaitAsList() }

    override suspend fun delete(chatId: Long, messageIds: List<ByteArray>, withdrawn: List<Withdrawn>): Int = write {
        // SQLite takes a limited number of arguments.
        val count = messageIds.chunked(500).sumOf { rows.deleteMessages(chatId, it).toInt() }
        for (part in withdrawn) {
            rows.deleteUntriedFrom(chatId, part.epoch, part.author.toLong(), part.from)
            for (packet in part.packets) {
                insert(chatId, packet, opened = true, part = null)
                raise(chatId, part.epoch, part.author, part.author, packet.counter)
            }
            for (text in part.renumbered) {
                rows.renumberText(new_id = text.newId, counter = text.counter, old_id = text.oldId)
                rows.renumberReplies(new_id = text.newId, chat_id = chatId, old_id = text.oldId)
            }
            rows.setSkipFrom(part.from.takeIf { part.packets.isEmpty() }, chatId, part.epoch)
        }
        count
    }

    override suspend fun sweep(packetsBeforeMs: Long, epochsBeforeMs: Long, maxEpochs: Int): List<ClosedEpoch> = write {
        val old = rows.packetsBefore(packetsBeforeMs).awaitAsList()
        if (old.isNotEmpty()) {
            rows.deletePacketsBefore(packetsBeforeMs)
            for (row in old) row.counter?.takeIf { it > 0 }?.let { giveUp(row.chat_id, row.epoch, row.author, it) }
        }
        val closed =
            rows
                .epochsWithKeys()
                .awaitAsList()
                .groupBy { it.chat_id }
                .values
                .flatMap { epochs ->
                    epochs.filterIndexed { i, epoch ->
                        epoch.replaced_at.let { it != null && (it < epochsBeforeMs || i >= maxEpochs) }
                    }
                }
        close(closed)
    }

    override suspend fun closeOld(chatId: Long, maxEpochs: Int): List<ClosedEpoch> = write {
        val old =
            rows
                .epochsOf(chatId)
                .awaitAsList()
                .filter { it.has_keys == 1L }
                .drop(maxEpochs)
                .filter { it.replaced_at != null }
        if (old.isEmpty()) emptyList() else close(old)
    }

    // Inside a transaction, all of them.

    private suspend fun isOfBlocked(list: GroupListRow) =
        database.isBlocked(list.people.first().fingerprint.copyOf(PEER_ID_SIZE))

    private suspend fun close(epochs: List<Group_epoch>): List<ClosedEpoch> {
        for (epoch in epochs) {
            rows.dropKeys(epoch.chat_id, epoch.epoch)
            rows.deletePacketsOfEpoch(epoch.chat_id, epoch.epoch)
            rows.deleteSeenOfOthers(epoch.chat_id, epoch.epoch)
        }
        if (rows.epochsAreEmpty().awaitAsOne()) rows.deleteEmptyEpochs()
        if (rows.formerMembersAreThere().awaitAsOne()) rows.deleteFormerMembers()
        return epochs.map { ClosedEpoch(it.chat_id, it.epoch) }
    }

    private suspend fun epochOf(chatId: Long, epoch: Long): Group_epoch? =
        rows.epochsOf(chatId).awaitAsList().firstOrNull { it.epoch == epoch && it.has_keys == 1L }

    /** The last counter this phone used for a text in [epoch]. */
    private suspend fun ownCounter(chatId: Long, epoch: Long): Long {
        val me = rows.epochsOf(chatId).awaitAsList().firstOrNull { it.epoch == epoch }?.me ?: return 0
        return rows.seenBy(chatId, epoch, me, me).awaitAsOneOrNull() ?: 0
    }

    private suspend fun raise(chatId: Long, epoch: Long, author: Int, member: Int, counter: Long) {
        rows.insertHas(chatId, epoch, author.toLong(), member.toLong(), counter)
        rows.raiseHas(counter, chatId, epoch, author.toLong(), member.toLong())
    }

    /** What this phone has of [author] without a gap, from [here] on. */
    private suspend fun extend(chatId: Long, epoch: Group_epoch, author: Long, here: Long): Long {
        var end = here
        while (true) {
            val next = rows.coveredAfter(chatId, epoch.epoch, author, end, EXTEND_STEP).awaitAsList()
            val from = end
            for (row in next) if (row.first_counter <= end + 1) end = row.counter else break
            if (end == from || next.last().counter != end || next.size < EXTEND_STEP) break
        }
        if (end > 0) raise(chatId, epoch.epoch, author.toInt(), epoch.me.toInt(), end)
        return end
    }

    /** The packets of [author] up to [counter] went: what is missing before it is not waited for any more. */
    private suspend fun giveUp(chatId: Long, epochNumber: Long, author: Long, counter: Long) {
        val epoch = rows.epochsOf(chatId).awaitAsList().firstOrNull { it.epoch == epochNumber } ?: return
        val here = rows.seenBy(chatId, epochNumber, author, epoch.me).awaitAsOneOrNull() ?: 0
        extend(chatId, epoch, author, maxOf(here, counter))
    }

    /** True when some went. */
    private suspend fun trim(chatId: Long, max: Int): Boolean {
        val over = rows.countPackets(chatId).awaitAsOne() - max
        if (over <= 0) return false
        for (row in rows.oldestPackets(chatId, over).awaitAsList()) {
            rows.deletePacket(chatId, row.epoch, row.author, row.counter)
            if (row.opened == 1L) giveUp(chatId, row.epoch, row.author, row.counter)
        }
        return true
    }

    private suspend fun insert(chatId: Long, packet: NewGroupPacket, opened: Boolean, part: GroupContent.Part?) {
        rows.insertPacket(
            chatId,
            packet.epoch,
            packet.author.toLong(),
            packet.counter,
            packet.first,
            packet.packet,
            packet.atMs,
            if (opened) 1 else 0,
            part?.index?.toLong(),
            part?.count?.toLong(),
            part?.body,
            if (packet.tried) 1 else 0,
        )
    }

    private suspend fun insert(chatId: Long, person: GroupPerson, epoch: Long) {
        rows.insertMember(
            chatId,
            person.index.toLong(),
            person.since,
            person.fingerprint.copyOf(PEER_ID_SIZE),
            person.fingerprint,
            person.noiseKey,
            person.signingKey,
            person.nickname,
            epoch,
        )
    }

    private suspend fun insert(chatId: Long, line: NewGroupLine, epoch: Long, counter: Long) {
        rows.insertMessage(
            message_id = line.messageId,
            chat_id = chatId,
            sender = line.sender,
            sender_name = line.senderName,
            epoch = epoch,
            counter = counter,
            parts = 1,
            sent_at = line.atMs,
            received_at = null,
            sort_key = line.atMs,
            kind = line.kind,
            body = line.body,
            reply_to = null,
            status = if (line.sender == null) GroupMessageStatus.SENT else GroupMessageStatus.RECEIVED,
            unread = 0,
        )
        line.people.forEachIndexed { i, person ->
            rows.insertLinePerson(line.messageId, i.toLong(), person.fingerprint, person.name)
        }
    }

    private suspend fun insert(chatId: Long, epoch: Long, text: NewGroupText, sortKey: Long, unread: Boolean) {
        rows.insertMessage(
            message_id = text.messageId,
            chat_id = chatId,
            sender = text.sender,
            sender_name = text.senderName,
            epoch = epoch,
            counter = text.counter,
            parts = text.parts.toLong(),
            sent_at = text.sentAtMs,
            received_at = text.receivedAtMs,
            sort_key = sortKey,
            kind = text.kind,
            body = text.body,
            reply_to = text.replyTo,
            status = if (text.sender == null) GroupMessageStatus.QUEUED else GroupMessageStatus.RECEIVED,
            unread = if (unread) 1 else 0,
        )
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(dispatchers.io) { block() }

    private suspend fun <T> write(block: suspend () -> T): T =
        withContext(dispatchers.io) { database.transactionWithResult { block() } }

    private companion object {
        const val PEER_ID_SIZE = 8
        const val EXTEND_STEP = 256L
    }
}
