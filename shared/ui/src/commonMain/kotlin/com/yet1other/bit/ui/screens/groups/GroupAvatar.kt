package com.yet1other.bit.ui.screens.groups

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.yet1other.bit.ui.common.IdentityAvatar

/** A group (ADR-061): the first letters of its [name] on one of the identity colours. Decorative for screen readers, as [IdentityAvatar]. */
@Composable
internal fun GroupAvatar(
    name: String,
    colorIndex: Int?,
    size: Dp,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    badge: (@Composable BoxScope.() -> Unit)? = null,
) = IdentityAvatar(groupInitials(name), colorIndex, size, modifier, selected = selected, badge = badge)

/** "Camp B" -> "CB", "Friends" -> "F": of the first two words that start with a letter or a digit, else the first character. */
internal fun groupInitials(name: String): String {
    val words = name.split(' ').filter { it.isNotEmpty() && it.first().isLetterOrDigit() }.take(2)
    if (words.isNotEmpty()) return words.joinToString("") { it.first().uppercase() }
    // An emoji is two units or more: half of one is no character.
    val first = name.firstOrNull() ?: return ""
    return if (first.isHighSurrogate()) name.take(2) else first.toString()
}
