package com.yet1other.bit.domain.group.model

import com.yet1other.bit.domain.group.GroupRepository

enum class GroupMembership {
    /** The question Join or Decline is open. No message of the group shows, and nothing can be written. */
    Invited,
    Member,

    /** The creator removed you: what you have stays to read, until [GroupRepository.leave]. */
    Removed,
}
