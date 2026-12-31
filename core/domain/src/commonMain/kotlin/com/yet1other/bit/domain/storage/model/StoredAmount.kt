package com.yet1other.bit.domain.storage.model

/**
 * [bytes] of one kind, of which [clearable] would go now. The rest stays: it waits in the Outbox, is offered to
 * somebody, or is still coming in.
 */
data class StoredAmount(val bytes: Long, val clearable: Long)
