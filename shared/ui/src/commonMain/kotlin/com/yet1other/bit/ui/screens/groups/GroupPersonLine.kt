package com.yet1other.bit.ui.screens.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.ui.common.AvatarBadge
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.common.VerifiedIcon
import com.yet1other.bit.ui.common.peerNameSpoken
import org.jetbrains.compose.resources.painterResource

/**
 * Somebody in a group: avatar, with the radar badge while they are in [reach], name, code and badge, and [line] under
 * them. One stop for a screen reader: "Sam, verified, fingerprint starts 7C41. Invited". [spoken] says it in other
 * words than [line].
 */
@Composable
internal fun GroupPersonLine(
    name: PeerName,
    avatar: Avatar,
    verified: Boolean,
    line: String?,
    modifier: Modifier = Modifier,
    reach: Boolean = false,
    spoken: String? = line,
) {
    val label = listOfNotNull(peerNameSpoken(name, verified), spoken).joinToString(". ")
    val radar = painterResource(Res.drawable.ic_radar)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space200),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PeerAvatar(
            avatar,
            name.initial,
            AvatarSize.Medium,
            badge = if (reach) ({ AvatarBadge(icon = radar) }) else null,
        )
        Column(Modifier.weight(1f)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space50),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PeerNameLine(name, MaterialTheme.typography.bodyLarge, Modifier.weight(1f, fill = false))
                if (verified) VerifiedIcon()
            }
            if (line != null)
                Text(
                    line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
        }
    }
}
