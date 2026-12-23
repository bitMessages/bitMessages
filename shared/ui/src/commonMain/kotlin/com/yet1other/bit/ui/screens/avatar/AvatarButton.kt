package com.yet1other.bit.ui.screens.avatar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.avatar_change_label
import com.yet1other.bit.resources.ic_edit
import com.yet1other.bit.ui.common.AvatarBadge
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.PeerAvatar
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The person's own 72 dp avatar, a button that opens the [AvatarPickerSheet], with an edit badge ringed in [ringColor],
 * the color behind it. Settings and the first launch show it. While [avatar] is null only its place is taken.
 */
@Composable
internal fun AvatarButton(
    avatar: Avatar?,
    initial: String,
    ringColor: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    if (avatar == null) {
        // The identity is read in a moment: only the place, so nothing jumps and no other avatar flashes.
        Spacer(Modifier.size(AvatarSize.ExtraLarge))
        return
    }
    val colors = MaterialTheme.colorScheme
    val label = stringResource(Res.string.avatar_change_label)
    PeerAvatar(
        avatar = avatar,
        initial = initial,
        size = AvatarSize.ExtraLarge,
        // Outer to the avatar's own clearAndSetSemantics, so the button and its label stay. Unbounded ripple: a clip
        // would cut the badge, which sits partly outside the circle.
        modifier = Modifier
            .clickable(
                interactionSource = null,
                indication = ripple(bounded = false, radius = AvatarSize.ExtraLarge / 2),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        badge = {
            AvatarBadge(
                icon = painterResource(Res.drawable.ic_edit),
                size = 28.dp,
                iconSize = 20.dp,
                ringColor = ringColor,
                containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
            )
        },
    )
}
