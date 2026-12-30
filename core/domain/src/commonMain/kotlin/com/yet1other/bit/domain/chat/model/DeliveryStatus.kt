package com.yet1other.bit.domain.chat.model

/**
 * Delivery of an own message (architecture §4.3; Sent = the next phone has it, ADR-028; Read = the peer's read receipt
 * reached it, ADR draft 2026-12-11). Failed and Cancelled come with M4. The UI maps each value to exactly one icon
 * (13-ui-coverage.md, status icon map).
 */
/** [Failed]: the Outbox gave up after its time limit (a voice note after 72 h, draft ADR-040 amendment §3a). */
enum class DeliveryStatus {
    Queued,
    Sending,
    Sent,
    Delivered,
    Read,
    Failed,
}
