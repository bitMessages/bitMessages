package com.yet1other.bit.messaging.group.model

import com.yet1other.bit.crypto.group.GroupSender
import com.yet1other.bit.transport.PeerId

internal class GroupMate(
    val peer: PeerId,
    val fingerprint: ByteArray,
    val signingKey: ByteArray,
    val nickname: String,
    val sender: GroupSender,
)
