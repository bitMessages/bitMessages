package com.yet1other.bit.messaging

import kotlinx.coroutines.flow.StateFlow

/** What this phone does for others. */
interface RelayCount {
    /**
     * Packets passed on for other phones since the process started, over every run of the mesh. Nothing of it is
     * stored.
     */
    val passedOn: StateFlow<Long>
}
