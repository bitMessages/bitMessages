package com.yet1other.bit.vault

import com.yet1other.bit.common.bytes.toHex

/** An epoch of a group. Never printed: it names the group. */
data class GroupEpochId(val groupId: String, val epoch: Long) {
    constructor(groupId: ByteArray, epoch: Long) : this(groupId.toHex(), epoch)

    override fun toString(): String = "GroupEpochId(***)"
}
