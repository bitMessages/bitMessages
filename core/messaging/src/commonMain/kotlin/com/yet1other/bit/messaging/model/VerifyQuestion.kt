package com.yet1other.bit.messaging.model

import com.yet1other.bit.transport.PeerId

/** [fingerprint] (8 groups) and [checkCode] (2) are of the keys that [peer] proved in its session. */
class VerifyQuestion(val id: Long, val peer: PeerId, val fingerprint: List<String>, val checkCode: List<String>)
