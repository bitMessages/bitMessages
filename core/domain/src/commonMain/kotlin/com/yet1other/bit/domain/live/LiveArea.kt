package com.yet1other.bit.domain.live

/**
 * [inArea]: other phones in the area now, those with a direct link. 0 = out of the area. [overOthers]: phones that can
 * be reached now only through other phones; none of them is also in [inArea]. [bluetoothOn]: the switch of this phone's
 * Bluetooth; null while it is not known, also when the mesh does not run. Only with true does a 0 mean that nobody is
 * there.
 *
 * [clockDiffers]: nobody can be reached, and a phone nearby was turned away a moment ago because its clock and the one
 * of this phone are too far apart (§5.7). Either of the two may be wrong. Never true while somebody can be reached: one
 * phone with a wrong clock must not bring the hint to everybody around it.
 */
data class LiveArea(
    val inArea: Int,
    val overOthers: Int = 0,
    val bluetoothOn: Boolean?,
    val clockDiffers: Boolean = false,
)
