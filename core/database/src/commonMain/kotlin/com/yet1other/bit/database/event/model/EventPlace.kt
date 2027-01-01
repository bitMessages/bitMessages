package com.yet1other.bit.database.event.model

import com.yet1other.bit.database.message.model.MessagePlace

/** Where an event stands among the messages of its chat: before those of the same moment, whose numbers start at 1. */
fun eventPlace(atMs: Long, id: ByteArray) = MessagePlace(atMs, senderSeq = 0, id)
