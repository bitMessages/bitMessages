package com.yet1other.bit.messaging.call

/** A key on its way from the inbox to its call; whoever does not keep it calls [forget]. */
internal class TalkKey(val bytes: ByteArray) {
    fun forget() = bytes.fill(0)
}
