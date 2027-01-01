package com.yet1other.bit.messaging.group

import com.yet1other.bit.database.group.GroupDao
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Who is in the group beside this phone, without who is blocked. Null: this phone is not in it. */
internal fun GroupDao.othersIn(chatId: Long): Flow<Set<PeerId>?> =
    combine(group(chatId), members(chatId)) { group, members ->
            if (group?.membership != GroupState.MEMBER) return@combine null
            members.filter { !it.you && !it.blocked }.mapTo(HashSet()) { PeerId.of(it.peer_id) }
        }
        .distinctUntilChanged()
