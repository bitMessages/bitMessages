package com.yet1other.bit.messaging.delivery.model

data class LinkAcks(
    val hopAcks: Long = 0,
    val timeoutsWithoutHopAck: Long = 0,
    val timeoutsInARow: Long = 0,
    val ended: Boolean = false,
)
