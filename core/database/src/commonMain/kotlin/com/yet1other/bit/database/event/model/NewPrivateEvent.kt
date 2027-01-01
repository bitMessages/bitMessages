package com.yet1other.bit.database.event.model

/** [kind] of [PrivateEventKind], [outcome] of [PrivateEventOutcome]. [id]: 16 random bytes. */
class NewPrivateEvent(val id: ByteArray, val kind: String, val atMs: Long, val seconds: Long, val outcome: String)
