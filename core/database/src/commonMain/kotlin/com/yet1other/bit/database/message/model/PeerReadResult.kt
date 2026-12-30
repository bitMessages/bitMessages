package com.yet1other.bit.database.message.model

/**
 * What a peer's read mark did: how many messages became READ, and the edit that waited for the marked one, which goes
 * now.
 */
class PeerReadResult(val read: Long, val edit: EventEntry?)
