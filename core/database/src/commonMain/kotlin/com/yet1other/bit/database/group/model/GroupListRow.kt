package com.yet1other.bit.database.group.model

/** A list whose signature was checked. [me]: this phone's index in it. [avatar]: 3 bytes, as they came. */
class GroupListRow(
    val name: String,
    val revision: Long,
    val epoch: Long,
    val listHash: ByteArray,
    val keyCheck: ByteArray,
    val people: List<GroupPerson>,
    val me: Int,
    val avatar: Int = NO_AVATAR,
) {
    companion object {
        /** FF FF FF: the creator chose none, and every phone draws the one made from the group's id. */
        const val NO_AVATAR = 0xFF_FFFF
    }
}
