package com.yet1other.bit.ui.screens.groups

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.yet1other.bit.domain.peer.avatarInitial
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.ui.common.PeerAvatar

/**
 * A group (ADR-061), drawn as a person; a letter is the first of its [name]. [avatar] is null only until the group is
 * read.
 */
@Composable
internal fun GroupAvatar(
    name: String,
    avatar: Avatar?,
    size: Dp,
    modifier: Modifier = Modifier,
    badge: (@Composable BoxScope.() -> Unit)? = null,
) = PeerAvatar(avatar, avatarInitial(name), colorIndex = null, size, modifier, badge = badge)
