package com.yet1other.bit.messaging.group

import com.yet1other.bit.crypto.Fingerprint
import com.yet1other.bit.crypto.group.GroupEpochKeys
import com.yet1other.bit.crypto.group.GroupIds
import com.yet1other.bit.database.Group_member
import com.yet1other.bit.database.group.model.ClosedEpoch
import com.yet1other.bit.database.group.model.GroupAnswerEvent
import com.yet1other.bit.database.group.model.GroupListRow
import com.yet1other.bit.database.group.model.GroupMessageKind
import com.yet1other.bit.database.group.model.GroupPerson
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.database.group.model.LinePerson
import com.yet1other.bit.database.group.model.NewGroupLine
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.domain.identity.Nickname
import com.yet1other.bit.domain.outbox.OutboxTimeLimit
import com.yet1other.bit.messaging.group.model.GroupJob
import com.yet1other.bit.messaging.group.model.GroupNow
import com.yet1other.bit.messaging.inner.GroupPayload
import com.yet1other.bit.messaging.inner.InnerPayload
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.protocol.EstablishedPeer
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.protocol.SessionSendResult
import com.yet1other.bit.transport.PeerId
import kotlin.concurrent.Volatile

/**
 * The lists of the groups and their keys (docs/architecture/05-group-packets.md §4 to §6): what the creator changes and
 * tells each member, and what a member takes from the creator. Called in the turn of the engine.
 */
internal class GroupLists(
    private val on: GroupContext,
    private val texts: GroupTexts,
    private val nickname: suspend () -> String,
    /**
     * Runs a transaction that puts the event, if any, into the Outbox, and tells delivery of it; false: it wrote
     * nothing.
     */
    private val enqueueing: suspend (GroupAnswerEvent?, suspend () -> Boolean) -> Boolean,
) {

    private val epochs
        get() = on.epochs

    /** One stay of a person in a group of ours. */
    private data class Stay(val chatId: Long, val index: Long, val since: Long) {
        constructor(person: Group_member) : this(person.chat_id, person.idx, person.since)
    }

    /** What a person is being told. [isWhole]: they asked for the whole list. */
    private class Telling(
        val eventId: MessageId,
        val to: PeerId,
        val revision: Long,
        val isWhole: Boolean,
        var tries: Int = 0,
        var nextAtMs: Long = 0,
    )

    private val telling = LinkedHashMap<Stay, Telling>()

    /**
     * When a person last had the whole list sent, or a new epoch made, for an answer of theirs. Both go with the
     * process: a start is no way for them to have more.
     */
    private val whole = HashMap<Stay, Long>()
    private val epochsFor = HashMap<Stay, Long>()

    /** When a claim of a person to have a list they had not confirmed was last answered at once. */
    private val claims = HashMap<Stay, Long>()

    /** When an invitation that waits for its answer last changed. */
    private val asked = HashMap<Long, Long>()

    /** When this phone last told the creator that there are two lists with one number. */
    private val doubted = HashMap<Long, Long>()

    /** True once in [everyMs] for this [key]. */
    private fun <K> HashMap<K, Long>.isTimeFor(key: K, everyMs: Long): Boolean {
        val now = on.clock.nowMs()
        if (this[key]?.let { now - it < everyMs } == true) return false
        this[key] = now
        return true
    }

    /** The events that wait for a DELIVERY_ACK, for whoever sorts the acks. */
    @Volatile
    var awaited: Set<MessageId> = emptySet()
        private set

    // --- the creator -------------------------------------------------------------------------------------

    suspend fun create(rawName: String, members: Set<PeerId>, avatar: Int?): CreateGroupResult {
        val name = GroupLimits.normalizeName(rawName) ?: return CreateGroupResult.Invalid
        val others =
            if (members.size < GroupLimits.MAX_MEMBERS) newPeople(members, since = 1, 1..members.size) else null
        if (others == null) return CreateGroupResult.Invalid
        val own = epochs.own
        val me =
            GroupPerson(
                0,
                1,
                own.fingerprint,
                own.noiseStatic.publicKey,
                own.signing.publicKey,
                Nickname.announced(nickname()),
            )
        val nonce = on.random.next(GroupIds.NONCE_SIZE)
        val groupId = GroupIds.groupId(own.fingerprint, nonce)
        val list = GroupList(name, avatar ?: GroupListRow.NO_AVATAR, revision = 1, epoch = 1, listOf(me) + others)
        val key = on.random.next(GroupEpochKeys.KEY_SIZE)
        val keys = GroupEpochKeys.of(groupId, 1, key)
        val lines = listOfNotNull(line(GroupMessageKind.CREATED, body = name), invited(others))
        val now = on.wall.nowEpochMs()
        val chat = keys.used {
            epochs.create(groupId, keys, 1, list.people, me = 0, key = key) {
                on.rows.create(
                    groupId,
                    nonce,
                    GroupState.MEMBER,
                    list.row(keys.keyCheck, me = 0),
                    joined = setOf(0),
                    lines,
                    now,
                )
            }
        }
        checkNotNull(chat) { "a new id" }
        on.soon(GroupJob.Tell(chat), 0)
        return CreateGroupResult.Created(ChatId(chat))
    }

    suspend fun add(chatId: Long, members: Set<PeerId>): GroupChangeResult {
        val group = mine(chatId) ?: return GroupChangeResult.NotAllowed
        val here = group.people.mapTo(HashSet()) { it.idx.toInt() }
        val free = (1..GroupEpochKeys.MAX_INDEX).filter { it !in here }
        if (
            members.isEmpty() ||
                group.people.size + members.size > GroupLimits.MAX_MEMBERS ||
                group.people.any { PeerId.of(it.peer_id) in members }
        ) {
            return GroupChangeResult.Invalid
        }
        val new = newPeople(members, group.row.revision + 1, free) ?: return GroupChangeResult.Invalid
        change(group, group.people.map { it.person() } + new, listOfNotNull(invited(new)))
        return GroupChangeResult.Done
    }

    suspend fun remove(chatId: Long, member: PeerId): GroupChangeResult {
        val group = mine(chatId) ?: return GroupChangeResult.NotAllowed
        val gone =
            group.people.firstOrNull { PeerId.of(it.peer_id) == member && it.idx != 0L }
                ?: return GroupChangeResult.Invalid
        takeOut(group, listOf(gone))
        return GroupChangeResult.Done
    }

    suspend fun rename(chatId: Long, rawName: String): GroupChangeResult {
        val group = mine(chatId) ?: return GroupChangeResult.NotAllowed
        val name = GroupLimits.normalizeName(rawName) ?: return GroupChangeResult.Invalid
        if (name != group.row.name)
            redraw(group, name, group.row.avatar.toInt(), line(GroupMessageKind.RENAMED, body = name))
        return GroupChangeResult.Done
    }

    /** [avatar]: 3 bytes; null: back to the one of the group's id. */
    suspend fun setAvatar(chatId: Long, avatar: Int?): GroupChangeResult {
        val group = mine(chatId) ?: return GroupChangeResult.NotAllowed
        val bits = avatar ?: GroupListRow.NO_AVATAR
        if (bits.toLong() != group.row.avatar) redraw(group, group.row.name, bits, line(GroupMessageKind.AVATAR))
        return GroupChangeResult.Done
    }

    /** A new revision in the same epoch. */
    private suspend fun redraw(group: GroupNow, name: String, avatar: Int, line: NewGroupLine) {
        val list = GroupList(name, avatar, group.row.revision + 1, group.row.epoch, group.people.map { it.person() })
        check(
            on.rows.change(
                group.chatId,
                list.row(group.row.key_check, me = 0),
                emptySet(),
                listOf(line),
                on.wall.nowEpochMs(),
            ),
        )
        epochs.refresh(group.chatId)
        on.soon(GroupJob.Tell(group.chatId), 0)
    }

    private fun mine(chatId: Long): GroupNow? = epochs.group(chatId)?.takeIf { it.isMine && it.isMember }

    /** Null when one of them cannot be in a group: unknown keys, blocked, an older app, this phone. */
    private suspend fun newPeople(members: Set<PeerId>, since: Long, free: Iterable<Int>): List<GroupPerson>? {
        if (members.isEmpty()) return emptyList()
        val rows = on.rows.peopleWithKeys(members.map { it.toBytes() })
        if (rows.size != members.size || epochs.self in members || rows.any { !knowsGroups(it.capabilities) })
            return null
        return rows.zip(free) { row, index ->
            val noiseKey = checkNotNull(row.noise_key)
            val signingKey = checkNotNull(row.signing_key)
            val name =
                row.nickname?.let(Nickname::shown)?.let(Nickname::announced) ?: PeerId.of(row.peer_id).shortCode()
            GroupPerson(index, since, Fingerprint.of(noiseKey, signingKey), noiseKey, signingKey, name)
        }
    }

    private fun knowsGroups(capabilities: Long?) =
        capabilities != null && PeerCapabilities(capabilities.toInt()).has(PeerCapabilities.GROUPS)

    private suspend fun takeOut(group: GroupNow, gone: List<Group_member>) {
        // Who left has a line of that, and an invitation nobody answered goes in silence.
        val lines =
            gone
                .filter { it.joined_epoch != null && it.left_epoch == null }
                .map { line(GroupMessageKind.REMOVED, people = listOf(it.linePerson())) }
        change(group, (group.people - gone.toSet()).map { it.person() }, lines)
    }

    suspend fun left(group: GroupNow) {
        val gone = group.people.filter { it.left_epoch != null && it.idx != 0L }
        if (gone.isNotEmpty() && group.isMine && group.isMember) takeOut(group, gone)
    }

    /** A new epoch with a key of its own. [ahead]: more than one step, to get past numbers an older self used. */
    private suspend fun change(group: GroupNow, people: List<GroupPerson>, lines: List<NewGroupLine>, ahead: Long = 0) {
        val list =
            GroupList(
                group.row.name,
                group.row.avatar.toInt(),
                group.row.revision + 1 + ahead,
                group.row.epoch + 1 + ahead,
                people.sortedBy { it.index },
            )
        val key = on.random.next(GroupEpochKeys.KEY_SIZE)
        val keys = GroupEpochKeys.of(group.row.group_id, list.epoch, key)
        val done = keys.used {
            epochs.create(group.row.group_id, keys, list.epoch, list.people, me = 0, key = key) {
                group.chatId.takeIf {
                    on.rows.change(it, list.row(keys.keyCheck, me = 0), emptySet(), lines, on.wall.nowEpochMs())
                }
            }
        }
        checkNotNull(done) { "a list of ours" }
        on.soon(GroupJob.Tell(group.chatId), 0)
        on.afterwards {
            closeOld(group.chatId)
            for (epoch in epochs.of(group.chatId)) if (!isWanted(epoch)) epochs.eraseKey(epoch)
        }
    }

    /** What the chains are made of goes after [use]. */
    private inline fun <T> GroupEpochKeys.used(use: () -> T): T =
        try {
            use()
        } finally {
            destroy()
        }

    /** Not only at the sweep: a creator can make many in an hour. */
    private suspend fun closeOld(chatId: Long) = epochs.close(on.rows.closeOld(chatId))

    /**
     * Somebody may still need the key of [epoch] from its creator: nobody gets that of an old one, and it is kept for
     * 72 h at the most.
     */
    private fun isWanted(epoch: GroupEpoch): Boolean {
        val group = epochs.group(epoch.chatId)
        return group?.row?.epoch == epoch.epoch &&
            on.wall.nowEpochMs() - epoch.sinceMs < GroupTexts.KEPT_MS &&
            group.people.any { it.idx != 0L && it.has_revision < epoch.revision }
    }

    /** Somebody lacks the key, and it is erased here: one more epoch, at most one an hour. False: not now. */
    private suspend fun renew(group: GroupNow): Boolean {
        val last = epochs.current(group)?.sinceMs
        val wait = if (last == null) 0 else last + RENEW_EVERY_MS - on.wall.nowEpochMs()
        // A clock that was set back must not hold it up for ever.
        if (wait in 1..RENEW_EVERY_MS) {
            on.soon(GroupJob.Tell(group.chatId), wait)
            return false
        }
        change(group, group.people.map { it.person() }, emptyList())
        return true
    }

    // --- telling -----------------------------------------------------------------------------------------

    /** Somebody came into reach, or has a new session. */
    suspend fun met(peers: Set<PeerId>) {
        for (told in telling.values) if (told.to in peers) {
            told.tries = 0
            told.nextAtMs = 0
        }
        for (group in epochs.all) {
            val waits =
                if (group.isMine) {
                    group.isMember &&
                        (epochs.isLost(group) ||
                            group.people.any {
                                PeerId.of(it.peer_id) in peers && it.has_revision < group.row.revision && it.idx != 0L
                            } ||
                            on.rows.untold(group.chatId).any { PeerId.of(it.peer_id) in peers })
                } else {
                    epochs.isLost(group) && group.creator in peers
                }
            if (waits) on.soon(GroupJob.Tell(group.chatId), on.between(500, 1_500))
        }
    }

    suspend fun tell(chatId: Long) {
        val group = epochs.group(chatId) ?: return
        if (!group.isMine) return if (epochs.isLost(group)) askForKeys(group) else Unit
        if (!group.isMember) return
        if (group.people.any { it.left_epoch != null && it.idx != 0L }) return left(group)
        val epoch = epochs.current(group) ?: return Unit.also { renew(group) }
        val reachable = on.run?.let { it.reachable.value + it.session.established.value }.orEmpty()
        val now = on.clock.nowMs()
        val late =
            group.people.filter {
                it.idx != 0L && (it.has_revision < group.row.revision || telling[Stay(it)]?.isWhole == true)
            }
        val out =
            on.rows.untold(chatId).filter { person ->
                // They are back: the newer list says all.
                val isBack = group.people.any { it.peer_id.contentEquals(person.peer_id) }
                if (isBack) on.rows.confirmed(chatId, person.idx.toInt(), person.since, group.row.revision)
                !isBack
            }
        val open = (late + out).mapTo(HashSet(), ::Stay)
        telling.keys.removeAll { it.chatId == chatId && it !in open }
        var next = Long.MAX_VALUE
        var sent = 0
        for (person in late + out) {
            val peer = PeerId.of(person.peer_id)
            // Met again, or in a session: [met] plans it anew.
            if (peer !in reachable) continue
            val stay = Stay(person)
            val old = telling[stay]
            val told =
                if (old?.revision == group.row.revision) old
                else {
                    Telling(
                            MessageId.of(on.random.next(MessageId.SIZE)),
                            peer,
                            group.row.revision,
                            isWhole = old?.isWhole == true,
                        )
                        .also { telling[stay] = it }
                }
            if (told.nextAtMs > now || sent == IN_ONE_GO) {
                next = minOf(next, maxOf(told.nextAtMs, now + PAUSE_MS))
                continue
            }
            val isOut = person.epoch_to != null
            if (!isOut && epoch.key == null && (told.isWhole || person.has_revision < epoch.revision)) {
                // Only for somebody who can take it now.
                if (peer in on.able) {
                    if (renew(group)) return
                } else {
                    on.meet(peer)
                    told.nextAtMs = now + SESSION_MS
                    next = minOf(next, told.nextAtMs)
                }
                continue
            }
            val result = on.tell(peer, message(group, epoch, person, told, isOut))
            told.nextAtMs =
                now +
                    if (result is SessionSendResult.Sent) PAUSES_MS[told.tries.coerceAtMost(PAUSES_MS.lastIndex)]
                    else (SESSION_MS shl told.tries.coerceAtMost(6))
            told.tries++
            sent++
            next = minOf(next, told.nextAtMs)
        }
        awaited = telling.values.mapTo(HashSet()) { it.eventId }
        if (next != Long.MAX_VALUE) on.soon(GroupJob.Tell(chatId), next - now)
    }

    private suspend fun message(
        group: GroupNow,
        epoch: GroupEpoch,
        person: Group_member,
        told: Telling,
        isOut: Boolean,
    ): GroupPayload {
        val row = group.row
        val people = group.people.map { it.person() }
        val signature =
            GroupList(row.name, row.avatar.toInt(), row.revision, row.epoch, people)
                .sign(epochs.own.signing.privateKey, row.group_id, row.key_check)
        val joined = group.people.filter { it.joined_epoch != null }.mapTo(HashSet()) { it.idx.toInt() }
        if (isOut)
            return GroupPayload.KeyUpdate(
                told.eventId,
                row.group_id,
                row.revision,
                row.epoch,
                row.key_check,
                row.list_hash,
                signature,
            )
        val base = person.has_revision
        val before = if (told.isWhole || base == 0L) emptyList() else on.rows.peopleAt(group.chatId, base)
        val stay = before.mapTo(HashSet()) { it.idx to it.since }
        val now = group.people.mapTo(HashSet()) { it.idx to it.since }
        val added = group.people.filter { (it.idx to it.since) !in stay }
        if (before.isEmpty() || added.size > GroupPayload.MAX_ADDED) {
            return GroupPayload.Invite(
                told.eventId,
                row.nonce,
                row.revision,
                row.epoch,
                row.name,
                row.avatar.toInt(),
                checkNotNull(epoch.key),
                people,
                signature,
                joined,
            )
        }
        return GroupPayload.KeyUpdate(
            told.eventId,
            row.group_id,
            row.revision,
            row.epoch,
            row.key_check,
            row.list_hash,
            signature,
            base,
            key = if (base < epoch.revision) checkNotNull(epoch.key) else null,
            name = row.name,
            avatar = row.avatar.toInt(),
            added = added.map { it.person() },
            removed = before.filter { (it.idx to it.since) !in now }.mapTo(HashSet()) { it.idx.toInt() },
            joined = joined,
        )
    }

    suspend fun acked(from: PeerId, ids: List<MessageId>) {
        for ((stay, told) in
            telling.entries.filter { it.value.eventId in ids && it.value.to == from }.map { it.toPair() }) {
            on.rows.confirmed(stay.chatId, stay.index.toInt(), stay.since, told.revision)
            telling.remove(stay)
            val group = epochs.refresh(stay.chatId) ?: continue
            val epoch = epochs.current(group) ?: continue
            if (!isWanted(epoch)) on.afterwards { epochs.eraseKey(epoch) }
        }
        awaited = telling.values.mapTo(HashSet()) { it.eventId }
    }

    /** What a member says to the creator. */
    suspend fun answered(from: PeerId, answer: GroupPayload.Answer) {
        val group = epochs.byGroupId(answer.groupId)
        val person = group?.people?.firstOrNull { PeerId.of(it.peer_id) == from }
        if (group == null || !group.isMine || !group.isMember || person == null) {
            // A group that is gone here, or somebody who is out: there is nothing left to do for it.
            return ack(from, answer.eventId)
        }
        when {
            // They were added anew since they said it.
            answer.declined && answer.revision < person.since -> Unit
            answer.declined -> {
                takeOut(group, listOf(person))
                on.rows.confirmed(
                    group.chatId,
                    person.idx.toInt(),
                    person.since,
                    epochs.group(group.chatId)?.row?.revision ?: return,
                )
                telling.remove(Stay(person))
            }
            answer.revision > group.row.revision -> {
                val ahead = answer.revision - group.row.revision
                if (
                    ahead > MAX_AHEAD ||
                        person.joined_epoch == null ||
                        !epochsFor.isTimeFor(Stay(person), RENEW_EVERY_MS)
                )
                    return refused()
                // An older self told them more: go on after that. Whoever was added since then and has confirmed
                // nothing comes with the new number: for those who are ahead somebody new
                // with a number from before their list would be a list that does not follow.
                val people =
                    group.people.map { person ->
                        val isNew = person.idx != 0L && person.has_revision == 0L && person.joined_epoch == null
                        person.person(since = if (isNew) answer.revision + 1 else person.since)
                    }
                change(group, people, emptyList(), ahead)
            }
            // Their word that they have this one did not get here before the next one went out: the change from there
            // is enough. The whole list may need a new epoch, and that an hour.
            answer.revision > person.has_revision && answer.revision < group.row.revision -> {
                on.rows.confirmed(group.chatId, person.idx.toInt(), person.since, answer.revision)
                epochs.refresh(group.chatId)
                // One claim after the other costs no message more: what goes to them is repeated anyway, and begins at
                // the claimed one from now on.
                if (claims.isTimeFor(Stay(person), WHOLE_EVERY_MS)) {
                    telling.remove(Stay(person))
                    on.soon(GroupJob.Tell(group.chatId), 0)
                }
            }
            // What they were sent already goes on being repeated until they have it.
            !whole.isTimeFor(Stay(person), WHOLE_EVERY_MS) -> Unit
            else -> {
                telling[Stay(person)] =
                    Telling(MessageId.of(on.random.next(MessageId.SIZE)), from, group.row.revision, isWhole = true)
                on.soon(GroupJob.Tell(group.chatId), 0)
            }
        }
        ack(from, answer.eventId)
    }

    suspend fun eraseOldKeys() {
        for (epoch in epochs.open) if (!isWanted(epoch)) epochs.eraseKey(epoch)
    }

    // --- a member ----------------------------------------------------------------------------------------

    suspend fun invited(from: PeerId, invite: GroupPayload.Invite) {
        val creator = on.run?.session?.establishedPeer(from) ?: return
        val own = epochs.own.fingerprint
        val list = GroupList(invite.name, invite.avatar, invite.revision, invite.epoch, invite.people)
        val groupId = GroupIds.groupId(creator.fingerprint, invite.nonce)
        val me = invite.people.firstOrNull { it.fingerprint.contentEquals(own) }
        val keys = GroupEpochKeys.of(groupId, invite.epoch, invite.key)
        invite.key.fill(0)
        keys.used { invited(from, invite, creator, groupId, list, me, keys) }
    }

    private suspend fun invited(
        from: PeerId,
        invite: GroupPayload.Invite,
        creator: EstablishedPeer,
        groupId: ByteArray,
        list: GroupList,
        me: GroupPerson?,
        keys: GroupEpochKeys,
    ) {
        if (
            !list.isSound ||
                !list.people.first().fingerprint.contentEquals(creator.fingerprint) ||
                me == null ||
                me.index == 0 ||
                !GroupList.isSigned(
                    creator.signingKey,
                    groupId,
                    list.revision,
                    list.epoch,
                    keys.keyCheck,
                    list.hash,
                    invite.signature,
                )
        ) {
            return refused()
        }
        val group = epochs.byGroupId(groupId)
        if (group == null) return asked(from, invite, groupId, list, keys, me)
        if (!group.isMember && on.isBlocked(from)) return refused()
        val row = group.row
        when {
            list.revision < row.revision -> askWholeList(from, group)
            row.membership == GroupState.REMOVED && on.rows.goneSince(groupId) == me.since ->
                alreadyDeclined(from, invite, groupId)
            list.revision == row.revision -> {
                // Of two lists with one number the first one stays.
                if (!list.hash.contentEquals(row.list_hash) || !keys.keyCheck.contentEquals(row.key_check))
                    return doubt(from, group)
                if (epochs.isLost(group)) epochs.restore(group, keys, list.people)
                ack(from, invite.eventId)
            }
            isTooSoon(group) -> refused()
            else -> if (take(group, list, keys, invite.joined)) ack(from, invite.eventId) else refused()
        }
    }

    /** An invitation to a group this phone does not have. */
    private suspend fun asked(
        from: PeerId,
        invite: GroupPayload.Invite,
        groupId: ByteArray,
        list: GroupList,
        keys: GroupEpochKeys,
        me: GroupPerson,
    ) {
        if (on.isBlocked(from)) return refused()
        if (on.rows.goneSince(groupId) == me.since) {
            return alreadyDeclined(from, invite, groupId)
        }
        val open = on.rows.openInvitations().values
        if (open.size >= MAX_OPEN || open.count { PeerId.of(it) == from } >= MAX_OPEN_OF_ONE) return refused()
        val creator = list.people.first()
        val line = line(GroupMessageKind.INVITED, by = creator, people = listOf(LinePerson(null, null)))
        val chat =
            epochs.create(groupId, keys, list.epoch, list.people, me.index, key = null) {
                on.rows.create(
                    groupId,
                    invite.nonce,
                    GroupState.INVITED,
                    list.row(keys.keyCheck, me.index),
                    invite.joined.inList(list, me.index),
                    listOf(line),
                    on.wall.nowEpochMs(),
                )
            }
        if (chat != null) ack(from, invite.eventId)
    }

    /** Declined or left, and the word of it did not get there. */
    private suspend fun alreadyDeclined(from: PeerId, invite: GroupPayload.Invite, groupId: ByteArray) {
        ack(from, invite.eventId)
        on.tell(
            from,
            GroupPayload.Answer(
                MessageId.of(on.random.next(MessageId.SIZE)),
                groupId,
                invite.revision,
                declined = true,
            ),
        )
    }

    suspend fun updated(from: PeerId, update: GroupPayload.KeyUpdate) {
        val group = epochs.byGroupId(update.groupId)
        if (group?.isMember != true && on.isBlocked(from)) return refused()
        val creator = group?.people?.first()
        val isOut = update.base == null && update.key == null
        if (group == null || creator == null) {
            // Out of a group that is gone here already; else this phone lost it, and the whole list brings it back.
            return if (isOut || on.rows.goneSince(update.groupId) != null) ack(from, update.eventId)
            else askWholeList(from, update.groupId, revision = 0)
        }
        if (
            group.isMine ||
                PeerId.of(creator.peer_id) != from ||
                on.run?.session?.establishedPeer(from)?.fingerprint?.contentEquals(creator.fingerprint) != true ||
                !GroupList.isSigned(
                    creator.signing_key,
                    update.groupId,
                    update.revision,
                    update.epoch,
                    update.keyCheck,
                    update.listHash,
                    update.signature,
                )
        ) {
            return refused()
        }
        val row = group.row
        if (isOut) {
            when {
                row.membership == GroupState.REMOVED -> Unit
                update.revision <= row.revision -> return askWholeList(from, group)
                // Taken back before it was answered.
                row.membership == GroupState.INVITED -> end(group, answer = null, update.revision)
                else -> {
                    on.rows.removed(
                        group.chatId,
                        update.revision,
                        line(GroupMessageKind.REMOVED, by = creator.person(), people = listOf(LinePerson(null, null))),
                        on.wall.nowEpochMs(),
                    )
                    epochs.refresh(group.chatId)
                }
            }
            return ack(from, update.eventId)
        }
        if (
            update.revision == row.revision &&
                update.listHash.contentEquals(row.list_hash) &&
                row.membership != GroupState.REMOVED &&
                !epochs.isLost(group)
        ) {
            return ack(from, update.eventId)
        }
        if (update.revision == row.revision && !update.listHash.contentEquals(row.list_hash)) return doubt(from, group)
        if (update.revision <= row.revision || update.base != row.revision || row.membership == GroupState.REMOVED)
            return askWholeList(from, group)
        val stay = group.people.map { it.person() }.filter { it.index !in update.removed }
        val list =
            GroupList(
                update.name ?: row.name,
                update.avatar ?: row.avatar.toInt(),
                update.revision,
                update.epoch,
                (stay + update.added).sortedBy { it.index },
            )
        val keys = update.key?.let { GroupEpochKeys.of(update.groupId, update.epoch, it) }
        update.key?.fill(0)
        val fits =
            list.isSound &&
                list.hash.contentEquals(update.listHash) &&
                (keys?.keyCheck ?: row.key_check).contentEquals(update.keyCheck) &&
                (keys != null) == (update.epoch > row.epoch) &&
                list.people.any { it.fingerprint.contentEquals(epochs.own.fingerprint) }
        try {
            if (fits && isTooSoon(group)) return refused()
            if (fits && take(group, list, keys, update.joined)) ack(from, update.eventId) else askWholeList(from, group)
        } finally {
            keys?.destroy()
        }
    }

    /** Until the question is answered a change is taken once in 10 s; the creator says the last one again. */
    private fun isTooSoon(group: GroupNow) =
        group.row.membership == GroupState.INVITED &&
            asked[group.chatId]?.let { on.clock.nowMs() - it < ASKED_EVERY_MS } == true

    /** Takes a newer list that was checked. [keys]: of its epoch; null: the same as before. */
    private suspend fun take(group: GroupNow, list: GroupList, keys: GroupEpochKeys?, joined: Set<Int>): Boolean {
        val row = group.row
        val me = list.people.first { it.fingerprint.contentEquals(epochs.own.fingerprint) }
        val creator = list.people.first()
        // Taken out and added again: the user is asked again.
        val isAnew =
            row.membership == GroupState.REMOVED || me.since != group.people.first { it.idx.toInt() == group.me }.since
        // Before Join only the question itself stands in the chat.
        val lines =
            if (isAnew && row.membership != GroupState.INVITED)
                listOf(line(GroupMessageKind.INVITED, by = creator, people = listOf(LinePerson(null, null))))
            else if (row.membership == GroupState.INVITED) emptyList() else changes(group, list, creator)
        val isNewEpoch = list.epoch > row.epoch
        val keyCheck = keys?.keyCheck ?: row.key_check
        if (!isNewEpoch && (!keyCheck.contentEquals(row.key_check) || isAnew) || !isNext(group, list)) return false
        val write = suspend {
            group.chatId.takeIf {
                on.rows.change(
                    it,
                    list.row(keyCheck, me.index),
                    joined.inList(list, me.index),
                    lines,
                    on.wall.nowEpochMs(),
                    membership = if (isAnew) GroupState.INVITED else null,
                )
            }
        }
        val done =
            if (isNewEpoch) {
                epochs.create(row.group_id, keys ?: return false, list.epoch, list.people, me.index, key = null, write)
            } else {
                write()?.also { epochs.refresh(it) }
            }
        if (done == null) return false
        if (isAnew || row.membership == GroupState.INVITED) asked[group.chatId] = on.clock.nowMs()
        if (isNewEpoch) on.afterwards { closeOld(group.chatId) }
        return true
    }

    /**
     * An (index, since) is one person with one set of keys for ever: what the creator signed is then what this phone
     * uses. Somebody new came after the list that is here; one of a group this phone was taken out of may have come
     * before that.
     */
    private suspend fun isNext(group: GroupNow, list: GroupList): Boolean {
        val known = on.rows.everybody(group.chatId).associateBy { it.idx.toInt() to it.since }
        val last = if (group.row.membership == GroupState.REMOVED) 0 else group.row.revision
        return list.people.all { person ->
            when (val here = known[person.index to person.since]) {
                null -> person.since > last
                else ->
                    here.epoch_to == null &&
                        here.nickname == person.nickname &&
                        here.fingerprint.contentEquals(person.fingerprint) &&
                        here.noise_key.contentEquals(person.noiseKey) &&
                        here.signing_key.contentEquals(person.signingKey)
            }
        }
    }

    /** What the creator changed, as lines of the chat. */
    private fun changes(group: GroupNow, list: GroupList, by: GroupPerson): List<NewGroupLine> {
        val before = group.people.mapTo(HashSet()) { it.idx.toInt() to it.since }
        val now = list.people.mapTo(HashSet()) { it.index to it.since }
        val gone =
            group.people.filter {
                (it.idx.toInt() to it.since) !in now && it.joined_epoch != null && it.left_epoch == null
            }
        val new = list.people.filter { (it.index to it.since) !in before }
        return gone.map { line(GroupMessageKind.REMOVED, by, listOf(it.linePerson())) } +
            listOfNotNull(
                invited(new, by),
                line(GroupMessageKind.RENAMED, by, body = list.name).takeIf { list.name != group.row.name },
                line(GroupMessageKind.AVATAR, by).takeIf { list.avatar.toLong() != group.row.avatar },
            )
    }

    private suspend fun askForKeys(group: GroupNow) {
        askWholeList(group.creator, group)
        on.soon(GroupJob.Tell(group.chatId), ASK_AGAIN_MS)
    }

    /**
     * Another list with the number of the one here. The creator hears of it, but it repeats its own for ever: once an
     * hour is enough.
     */
    private suspend fun doubt(from: PeerId, group: GroupNow) {
        refused()
        if (doubted.isTimeFor(group.chatId, RENEW_EVERY_MS)) askWholeList(from, group)
    }

    private suspend fun askWholeList(from: PeerId, group: GroupNow) =
        askWholeList(from, group.row.group_id, group.row.revision)

    private suspend fun askWholeList(from: PeerId, groupId: ByteArray, revision: Long) {
        on.tell(
            from,
            GroupPayload.Answer(MessageId.of(on.random.next(MessageId.SIZE)), groupId, revision, declined = false),
        )
    }

    suspend fun join(chatId: Long): Boolean {
        val group = epochs.group(chatId)?.takeIf { it.row.membership == GroupState.INVITED } ?: return false
        val epoch = epochs.current(group) ?: return false
        val now = on.wall.nowEpochMs()
        val joined =
            texts.write(epoch, 1, { listOf(GroupInner.encode(GroupInner.Joined(now, it))) }) { packets ->
                on.rows.join(chatId, line(GroupMessageKind.JOINED, atMs = now), packets.single())
            }
        epochs.refresh(chatId)
        if (!joined) return false
        // Joined already; what it does not open now the next start opens.
        on.soon(GroupJob.Sweep, 0)
        texts.planHave(epoch)
        return true
    }

    /** Decline too. */
    suspend fun leave(chatId: Long) {
        // One whose rows make no sense goes too, and its keys with the next look at the store.
        val group =
            epochs.group(chatId)
                ?: return Unit.also {
                    on.rows.leave(chatId, answer = null, on.wall.nowEpochMs())
                    epochs.readAgain()
                }
        val now = on.wall.nowEpochMs()
        val answer =
            if (group.isMine || group.row.membership == GroupState.REMOVED || on.isBlocked(group.creator)) null
            else {
                val id = MessageId.of(on.random.next(MessageId.SIZE))
                val payload =
                    InnerPayload.encode(
                        GroupPayload.Answer(id, group.row.group_id, group.row.revision, declined = true),
                    )
                GroupAnswerEvent(
                    id.toBytes(),
                    group.creator.toBytes(),
                    payload,
                    now + OutboxTimeLimit.inWholeMilliseconds,
                )
            }
        end(group, answer, group.row.revision)
    }

    /** The group goes from this phone; an open question of one it was in before goes back to that. */
    private suspend fun end(group: GroupNow, answer: GroupAnswerEvent?, revision: Long) {
        val now = on.wall.nowEpochMs()
        var closed: List<ClosedEpoch>? = null
        val isDone =
            enqueueing(answer) {
                closed = on.rows.goBack(group.chatId, revision, answer, now)
                closed != null || on.rows.leave(group.chatId, answer, now, group.row.membership)
            }
        // A block that waited for the same lock ended the question first: what it left stays, and nobody is told.
        if (!isDone) return ended(group.chatId)
        closed?.let {
            epochs.refresh(group.chatId)
            epochs.close(it)
        } ?: epochs.forget(group.chatId)
        forget(group.chatId)
    }

    /** A block ended the open question of this chat in the tables. Asked again since then, it is open. */
    suspend fun ended(chatId: Long) {
        val group = epochs.refresh(chatId)
        if (group?.row?.membership == GroupState.INVITED) return
        epochs.closeGone(chatId)
        forget(chatId)
    }

    private fun forget(chatId: Long) {
        listOf(telling.keys, whole.keys, epochsFor.keys, claims.keys).forEach { all ->
            all.removeAll { it.chatId == chatId }
        }
        asked.remove(chatId)
        doubted.remove(chatId)
        awaited = telling.values.mapTo(HashSet()) { it.eventId }
        texts.forget(chatId)
        on.forget(chatId)
    }

    // --- small things ------------------------------------------------------------------------------------

    private suspend fun ack(to: PeerId, id: MessageId) {
        on.tell(to, InnerPayload.DeliveryAck(listOf(id)))
    }

    private fun refused() = on.count { it.copy(listsRefused = it.listsRefused + 1) }

    /** [by]: null is you. */
    private fun line(
        kind: String,
        by: GroupPerson? = null,
        people: List<LinePerson> = emptyList(),
        body: String = "",
        atMs: Long = on.wall.nowEpochMs(),
    ) =
        NewGroupLine(
            on.random.next(MessageId.SIZE),
            kind,
            by?.fingerprint?.copyOf(GroupTexts.SENDER_SIZE),
            by?.nickname,
            atMs,
            body,
            people,
        )

    private fun invited(people: List<GroupPerson>, by: GroupPerson? = null): NewGroupLine? =
        if (people.isEmpty()) null
        else {
            line(
                GroupMessageKind.INVITED,
                by,
                people.map { LinePerson(it.fingerprint.copyOf(GroupTexts.SENDER_SIZE), it.nickname) },
            )
        }

    private fun Group_member.linePerson() = LinePerson(fingerprint.copyOf(GroupTexts.SENDER_SIZE), nickname)

    private fun Group_member.person(since: Long = this.since) =
        GroupPerson(idx.toInt(), since, fingerprint, noise_key, signing_key, nickname)

    private fun GroupList.row(keyCheck: ByteArray, me: Int) =
        GroupListRow(name, revision, epoch, hash, keyCheck, people, me, avatar)

    /** Whether this phone joined only it knows. */
    private fun Set<Int>.inList(list: GroupList, me: Int): Set<Int> =
        list.people.mapTo(HashSet()) { it.index }.also { it.retainAll(this) } - me

    private companion object {
        /** Invitations without an answer. */
        const val MAX_OPEN = 20
        const val MAX_OPEN_OF_ONE = 3

        /** What an answer can move the numbers of a list by. */
        const val MAX_AHEAD = 1_000L
        const val RENEW_EVERY_MS = 3_600_000L
        const val WHOLE_EVERY_MS = 300_000L
        const val ASKED_EVERY_MS = 10_000L
        const val ASK_AGAIN_MS = 600_000L

        /** The biggest is 6 packets. */
        const val IN_ONE_GO = 4
        const val PAUSE_MS = 1_000L

        /** Until a session that a send began is there. */
        const val SESSION_MS = 3_000L
        val PAUSES_MS = longArrayOf(10_000, 20_000, 40_000, 80_000, 160_000, 300_000)
    }
}
