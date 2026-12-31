package com.yet1other.bit.domain.live

/**
 * [inArea]: other phones in the area now, those with a direct link. 0 = out of the area. [overOthers]: phones that can
 * be reached now only through other phones; none of them is also in [inArea]. [bluetoothOn]: the switch of this phone's
 * Bluetooth; null while it is not known, also when the mesh does not run. Only with true does a 0 mean that nobody is
 * there.
 */
data class LiveArea(val inArea: Int, val overOthers: Int = 0, val bluetoothOn: Boolean?)
