package com.yet1other.bit.database.group.model

/** One entry of the list the creator signs. [since]: the revision that added this person. */
class GroupPerson(
    val index: Int,
    val since: Long,
    val fingerprint: ByteArray,
    val noiseKey: ByteArray,
    val signingKey: ByteArray,
    val nickname: String,
)
