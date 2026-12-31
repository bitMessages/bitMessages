package com.yet1other.bit.database.file.model

import com.yet1other.bit.database.FileOf

/**
 * What a call did to a file. [file]: the row after it. [event]: tells the peer. [closed]: Outbox entries that ended
 * with the change; delivery must drop them.
 */
class FileChange(val file: FileOf, val event: QueuedFileEvent? = null, val closed: List<ByteArray> = emptyList())
