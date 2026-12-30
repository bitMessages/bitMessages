package com.yet1other.bit.domain.group.model

/** How far an own message of a group got: [delivered] of [members], the others who had joined when it was sent. */
data class GroupDelivery(val delivered: Int, val members: Int)
