package com.yet1other.bit.ui.screens.tab.settings.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextOverflow
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.tab.settings.ChatTitle
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.groups.GroupAvatar

/** The name of a chat as part of a sentence. */
@Composable
internal fun chatTitleText(title: ChatTitle): String =
    when (title) {
        is ChatTitle.Person -> peerNameText(title.name)
        is ChatTitle.Group -> "\u2068${title.name}\u2069"
    }

@Composable
internal fun ChatTitleAvatar(title: ChatTitle, avatar: Avatar?) =
    when (title) {
        is ChatTitle.Person -> PeerAvatar(avatar, title.name.initial, colorIndex = null, AvatarSize.Medium)
        is ChatTitle.Group -> GroupAvatar(title.name, avatar, AvatarSize.Medium)
    }

@Composable
internal fun ChatTitleLine(title: ChatTitle) =
    when (title) {
        is ChatTitle.Person -> PeerNameLine(title.name, MaterialTheme.typography.bodyLarge)
        is ChatTitle.Group ->
            Text(title.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
