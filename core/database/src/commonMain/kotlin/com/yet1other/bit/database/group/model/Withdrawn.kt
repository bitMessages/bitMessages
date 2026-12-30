package com.yet1other.bit.database.group.model

/**
 * Own texts of [epoch] that never left this phone go: the packets from the counter [from] on. The texts among them that
 * stay have new [packets] and are [renumbered]; with none, the next own packet names the counters from [from] on as
 * skipped.
 */
class Withdrawn(
    val epoch: Long,
    val author: Int,
    val from: Long,
    val packets: List<NewGroupPacket>,
    val renumbered: List<Renumbered>,
)
