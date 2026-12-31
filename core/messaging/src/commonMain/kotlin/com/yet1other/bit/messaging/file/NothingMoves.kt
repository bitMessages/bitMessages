package com.yet1other.bit.messaging.file

import com.yet1other.bit.messaging.file.model.FileJob
import com.yet1other.bit.messaging.model.MessageId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Before the runtime runs: every file waits. */
internal object NothingMoves : FileTransfer {
    override val moving: StateFlow<Set<MessageId>> = MutableStateFlow(emptySet())

    override fun send(job: FileJob) = Unit

    override fun receive(job: FileJob) = Unit

    override fun stop(id: MessageId) = Unit
}
