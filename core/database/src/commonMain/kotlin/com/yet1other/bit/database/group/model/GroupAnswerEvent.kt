package com.yet1other.bit.database.group.model

/** What this phone answers to the creator of a group (GROUP_ANSWER): it waits in the Outbox. */
class GroupAnswerEvent(val eventId: ByteArray, val creator: ByteArray, val payload: ByteArray, val expiresAtMs: Long)
