package com.yet1other.bit.database.group.model

import com.yet1other.bit.database.group.GroupDao

/**
 * A packet of the content chain as it goes over the air. [first] is below [counter] when its author skipped some.
 * [atMs]: its author's time. [tried]: an own one that goes to a link now, see [GroupDao.tried].
 */
class NewGroupPacket(
    val epoch: Long,
    val author: Int,
    val counter: Long,
    val packet: ByteArray,
    val atMs: Long,
    val first: Long = counter,
    val tried: Boolean = false,
)
