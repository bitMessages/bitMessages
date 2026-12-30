package com.yet1other.bit.transport.link

import com.yet1other.bit.transport.frame.ControlFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * How many bytes of Bulk frames one side sends without a credit coming back (ADR-022, option B). To be measured between
 * 8 and 64 KiB on the phones; change it only with those numbers in the ADR.
 */
const val BULK_CREDIT_WINDOW_BYTES = 16 * 1_024

/**
 * The credit of one link, in both directions (ADR-049, amendment 1, part 4). Bytes are those of the Bulk frames,
 * without the header of the link frame. All totals count from the link's start. [grant] may come from any thread;
 * everything else runs on the link manager's serial scope.
 */
internal class BulkCredit {
    // What we send.
    private var allowedTotal = 0L
    private var sentTotal = 0L

    /** Sent, and no credit came back for it yet. Each new credit gives back as much as it raises the total. */
    private var underWay = 0L

    // What we receive.
    private val grantedTotal = MutableStateFlow(0L)
    private var toldTotal = 0L
    private var receivedTotal = 0L

    val granted: Long
        get() = grantedTotal.value

    /** The neighbor's total. False: not higher than the last one, so nothing changed. */
    fun credited(totalBytes: Long): Boolean {
        if (totalBytes <= allowedTotal) return false
        underWay = maxOf(0, underWay - (totalBytes - allowedTotal))
        allowedTotal = totalBytes
        return true
    }

    /** Takes a frame of [size] bytes out of the credit; false if there is no room for it now. */
    fun take(size: Int): Boolean {
        if (sentTotal + size > allowedTotal || underWay + size > BULK_CREDIT_WINDOW_BYTES) return false
        sentTotal += size
        underWay += size
        return true
    }

    fun grant(bytes: Int) = grantedTotal.update { minOf(it + bytes, ControlFrame.MAX_CREDIT) }

    /** The total to tell the neighbor now; null if it was told already. */
    fun unsentGrant(): Long? = granted.takeIf { it > toldTotal }?.also { toldTotal = it }

    /** Whether a received frame of [size] bytes is within the grant. An empty one never is: it would cost nothing. */
    fun accept(size: Int): Boolean {
        if (size == 0 || receivedTotal + size > granted) return false
        receivedTotal += size
        return true
    }
}
