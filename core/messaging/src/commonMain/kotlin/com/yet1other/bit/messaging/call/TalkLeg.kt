package com.yet1other.bit.messaging.call

import com.yet1other.bit.transport.PeerId

/** The sound between this phone and [peer]: [talkId] is the one of the offer that was accepted. */
internal data class TalkLeg(val peer: PeerId, val talkId: Long)
