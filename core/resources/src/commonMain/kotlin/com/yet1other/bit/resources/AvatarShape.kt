package com.yet1other.bit.resources

import androidx.compose.runtime.Immutable

/** [name] is the shape's name in ADR-055, not a text for people. [paths] are drawn in order. */
@Immutable
class AvatarShape internal constructor(val name: String, vararg paths: AvatarPath) {
    val paths: List<AvatarPath> = paths.asList()
}
