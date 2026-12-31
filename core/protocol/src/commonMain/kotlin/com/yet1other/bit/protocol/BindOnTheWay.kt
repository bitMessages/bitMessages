package com.yet1other.bit.protocol

import com.yet1other.bit.transport.LinkId

/** A LINK_BIND of ours on its way: again until a hop ack says that the peer opened it. */
internal class BindOnTheWay(val link: LinkId, val epoch: Int) {
    var packets: Set<Long> = emptySet()
    var tries = 0
    var done = false
}
