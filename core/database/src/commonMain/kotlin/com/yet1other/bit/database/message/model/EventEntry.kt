package com.yet1other.bit.database.message.model

/** An Outbox entry of an event for delivery to send. */
class EventEntry(val eventId: ByteArray, val recipient: ByteArray)
