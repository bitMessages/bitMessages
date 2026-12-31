package com.yet1other.bit.messaging.model

/**
 * One look at the air, so the three always fit each other. Nobody of before is counted when Bluetooth was off since: a
 * peer is again with its next link, although [LiveStreamEvent.AreaChanged] still keeps it for its 10 s.
 *
 * [inArea]: with a Ready link, or lost less than 10 s ago. [overOthers]: only through other phones; nobody of [inArea].
 * [bluetoothOn]: null until the radio has said it, and while the runtime does not run; both numbers are 0 then, as with
 * false.
 *
 * [clockDiffers]: a frame was dropped for its time less than 2 min ago, and nobody has been reachable for 5 s since, so
 * that a phone with a right clock has had time to be counted. Always false beside a number above 0.
 */
data class LiveAround(
    val inArea: Int = 0,
    val overOthers: Int = 0,
    val bluetoothOn: Boolean? = null,
    val clockDiffers: Boolean = false,
)
