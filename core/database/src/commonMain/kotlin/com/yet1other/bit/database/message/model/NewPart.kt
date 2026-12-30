package com.yet1other.bit.database.message.model

/** One part of this phone's own content, with the id of its Outbox event. */
class NewPart(val index: Int, val partId: ByteArray, val data: ByteArray)
