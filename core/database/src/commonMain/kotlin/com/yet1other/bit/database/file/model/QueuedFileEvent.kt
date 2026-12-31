package com.yet1other.bit.database.file.model

import com.yet1other.bit.database.message.model.EventEntry

/**
 * What a change of a file queued: [event] goes to the peer now, [replaced] was not acked yet and must not be sent any
 * more.
 */
class QueuedFileEvent(val event: EventEntry, val replaced: ByteArray?)
