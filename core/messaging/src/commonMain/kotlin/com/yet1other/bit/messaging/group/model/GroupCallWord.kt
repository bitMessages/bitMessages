package com.yet1other.bit.messaging.group.model

import com.yet1other.bit.transport.PeerId

/**
 * What the host of a call says of it to the group (ADR-065). [people]: who is in it, the host included; nobody: it is
 * over. [seconds]: how long it goes on.
 */
internal data class GroupCallWord(val callId: Long, val host: PeerId, val seconds: Long, val people: List<PeerId>)
