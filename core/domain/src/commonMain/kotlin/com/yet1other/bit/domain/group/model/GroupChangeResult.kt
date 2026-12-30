package com.yet1other.bit.domain.group.model

enum class GroupChangeResult {
    Done,

    /** As [CreateGroupResult.Invalid]. */
    Invalid,

    /** The group is not yours, or you are out of it. */
    NotAllowed,
    NotStored,
}
