package com.yet1other.bit.transport

/**
 * [Directed]: ours, to the neighbor on that link. [Flooded]: ours, for a peer the neighbor relays to; its own queue, so
 * it never delays [Directed]. [Relay]: other phones' packets, behind those. [RelayedParts]: other phones' fragments of
 * a large packet, last ([LinkManager.sendWhole] is the way for our own). Bulk frames have their own way,
 * [LinkManager.sendBulk], and so has sound, [LinkManager.sendSpeech].
 */
enum class TrafficClass {
    Control,
    Directed,
    Broadcast,
    Flooded,
    Relay,
    RelayedParts,
}
