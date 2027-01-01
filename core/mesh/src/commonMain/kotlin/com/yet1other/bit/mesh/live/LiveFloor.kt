package com.yet1other.bit.mesh.live

/** Whose turn it is. [freeAtMs]: this phone may not talk before (monotonic); others go first after a turn. */
data class LiveFloor(val talk: LiveTalk? = null, val freeAtMs: Long = 0)
