package com.yet1other.bit.domain.group.model

import com.yet1other.bit.domain.peer.model.Peer

/** Message info of an own message of a group: whether [peer] has it. */
data class GroupReceipt(val peer: Peer, val delivered: Boolean)
