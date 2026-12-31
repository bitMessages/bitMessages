package com.yet1other.bit.crypto.group

import com.yet1other.bit.crypto.Sha256

object GroupIds {
    const val NONCE_SIZE = 16

    /** Names its creator: nobody else can sign a list for it, nor make a group with the id of another one (§4). */
    fun groupId(creatorFingerprint: ByteArray, nonce: ByteArray): ByteArray {
        require(creatorFingerprint.size == GroupEpochKeys.FINGERPRINT_SIZE && nonce.size == NONCE_SIZE)
        return Sha256.hash("bitmessage/group-new/1".encodeToByteArray() + creatorFingerprint + nonce)
            .copyOf(GroupEpochKeys.GROUP_ID_SIZE)
    }
}
