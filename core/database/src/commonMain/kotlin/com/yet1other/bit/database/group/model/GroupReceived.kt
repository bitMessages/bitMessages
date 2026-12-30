package com.yet1other.bit.database.group.model

import com.yet1other.bit.database.group.GroupDao

/** What [GroupDao.received] wrote. */
sealed interface GroupReceived {
    /** It was here, or its counter is behind what is here. */
    data object Known : GroupReceived

    /** The epoch or the group went meanwhile. */
    data object NoEpoch : GroupReceived

    /**
     * [upTo]: nothing of this author is missing up to there now. [text]: a new text is in the chat, [hidden] when its
     * author is blocked.
     */
    class Stored(val upTo: Long, val text: NewGroupText?, val hidden: Boolean, val trimmed: Boolean) : GroupReceived
}
