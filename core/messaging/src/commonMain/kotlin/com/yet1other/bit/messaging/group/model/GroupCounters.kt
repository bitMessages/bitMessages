package com.yet1other.bit.messaging.group.model

/** What the groups did, without a name (architecture §9.3). */
data class GroupCounters(
    /** Packets and payloads that came while the engine was too far behind; they come again. */
    val dropped: Long = 0,
    /** Contents of others that were new. */
    val received: Long = 0,
    /** With the tag of a group of ours, from somebody who is not in it, or not any more. */
    val fromStrangers: Long = 0,
    val badSignatures: Long = 0,
    val unreadable: Long = 0,
    /** Too many steps ahead of what is here. */
    val tooFar: Long = 0,
    val farJumps: Long = 0,
    val repeats: Long = 0,
    val haves: Long = 0,
    /** What this phone said of calls it hosts. */
    val callWords: Long = 0,
    /** Packets given to a neighbor that lacked them. */
    val given: Long = 0,
    /** Lists and keys that were not from the creator, not signed, not sound, or one too many. */
    val listsRefused: Long = 0,
    /** Payloads of somebody who is not a member. */
    val payloadsRefused: Long = 0,
    /** Payloads that came though this build does not announce groups. */
    val unasked: Long = 0,
    /** Work that the database or the key store did not take. */
    val failures: Long = 0,
    /** Groups that are here now and left out, as their rows make no sense. */
    val broken: Int = 0,
)
