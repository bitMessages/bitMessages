package com.yet1other.bit.feature.chat

/**
 * The status of an own message; the UI maps each value to one icon (13-ui-coverage.md, status icon map).
 * [Queued] to [Read] come from the domain `DeliveryStatus`. [Failed] (the Outbox time limit) is beyond the code
 * until M4: only Preview components use it, and the mapper maps the domain value 1:1 once `DeliveryStatus` has it.
 */
enum class MessageStatus { Queued, Sending, Sent, Delivered, Read, Failed }
