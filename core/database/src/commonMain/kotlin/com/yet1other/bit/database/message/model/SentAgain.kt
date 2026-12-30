package com.yet1other.bit.database.message.model

import com.yet1other.bit.database.message.MessageDao

/** What [MessageDao.sendAgain] did. */
sealed interface SentAgain {
    /** It waits. [entries]: what is left to send, the message first, then its parts in order. */
    class Waits(val recipient: ByteArray, val entries: List<ByteArray>) : SentAgain

    /** No own message of that chat that is waiting or failed, or its peer is blocked. Nothing changed. */
    data object NotInOutbox : SentAgain

    /** Failed, and too old to go again. Nothing changed. */
    data object TooOld : SentAgain
}
