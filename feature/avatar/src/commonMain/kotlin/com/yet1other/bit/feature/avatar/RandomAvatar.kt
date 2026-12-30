package com.yet1other.bit.feature.avatar

import com.yet1other.bit.domain.peer.model.Avatar

/** The first avatar of a new group: any shape in any colour, as there is no id yet to make one from (ADR-061). */
fun interface RandomAvatar {
    operator fun invoke(): Avatar
}
