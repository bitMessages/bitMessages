package com.yet1other.bit.domain.group

import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.model.Avatar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GroupLimitsTest {
    @Test fun aNameIsOneLine() = assertEquals("Camp B  east", GroupLimits.normalizeName("  Camp B\n\teast\u2028"))

    @Test
    fun aNameCannotReorderWhatIsAroundIt() =
        assertEquals("Camp B", GroupLimits.normalizeName("\u2067Ca\u202Emp\u2069 B\u200F\u061C"))

    @Test
    fun aNameHasSomethingToSee() {
        for (name in listOf("", " \n", "\u200B\u2060", "\u3164", "\u2069", "\u200D")) assertNull(
            GroupLimits.normalizeName(name),
        )
        // The joiners stay: emoji and Persian need them.
        for (name in listOf("👩‍🚒 watch", "می‌خواهم")) assertEquals(name, GroupLimits.normalizeName(name))
    }

    @Test
    fun aNormalNameStaysAsItIs() {
        for (raw in listOf("  a\u2069 ", "\u202E x", "Camp\u2028B")) {
            val name = checkNotNull(GroupLimits.normalizeName(raw))
            assertEquals(name, GroupLimits.normalizeName(name))
        }
    }

    @Test
    fun aNameCountsInBytes() {
        assertEquals("я".repeat(24), GroupLimits.normalizeName("я".repeat(24)))
        assertNull(GroupLimits.normalizeName("я".repeat(24) + "a"))
        assertNull(GroupLimits.normalizeName(" \n "))
    }

    @Test
    fun logsShowNoName() =
        assertEquals(
            "GroupSummary(***)",
            GroupSummary("Camp B", 8, 0, 4, GroupMembership.Member, Avatar.Letter(0)).toString(),
        )
}
