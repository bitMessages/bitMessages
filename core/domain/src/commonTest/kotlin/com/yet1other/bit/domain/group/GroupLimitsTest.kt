package com.yet1other.bit.domain.group

import com.yet1other.bit.domain.peer.Avatar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GroupLimitsTest {
    @Test
    fun aNameIsOneLine() = assertEquals("Camp B  east", GroupLimits.normalizeName("  Camp B\n\teast\u2028"))

    @Test
    fun aNameCountsInBytes() {
        assertEquals("я".repeat(24), GroupLimits.normalizeName("я".repeat(24)))
        assertNull(GroupLimits.normalizeName("я".repeat(24) + "a"))
        assertNull(GroupLimits.normalizeName(" \n "))
    }

    @Test
    fun logsShowNoName() = assertEquals("GroupSummary(***)", GroupSummary("Camp B", 8, 4, GroupMembership.Member, Avatar.Letter(0)).toString())
}
