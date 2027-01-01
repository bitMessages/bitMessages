package com.yet1other.bit.ui.screens.call.group

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.call.group.GroupCallComponent.Person
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.IdentityColors
import com.yet1other.bit.resources.LocalDarkTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_group_host
import com.yet1other.bit.resources.call_group_person_muted
import com.yet1other.bit.resources.call_group_person_speaking
import com.yet1other.bit.resources.groups_you
import com.yet1other.bit.resources.ic_graphic_eq_filled
import com.yet1other.bit.resources.ic_mic_off
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.call.component.callControlColor
import com.yet1other.bit.ui.screens.call.component.speakingEdge
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** One person in the call of a group. Only of this phone it is known that its microphone is off ([muted]). */
@Composable
internal fun GroupCallTile(person: Person, speaking: Boolean, muted: Boolean, modifier: Modifier = Modifier) {
    val own = if (person.isYou) stringResource(Res.string.groups_you) else peerNameText(person.peer.name)
    val name = if (person.isHost) stringResource(Res.string.call_group_host, own) else own
    val label =
        when {
            muted -> stringResource(Res.string.call_group_person_muted, name)
            speaking -> stringResource(Res.string.call_group_person_speaking, name)
            else -> name
        }
    val color = IdentityColors.of(person.peer.id.colorIndex, LocalDarkTheme.current).container
    val background = color.copy(alpha = TINT_ALPHA).compositeOver(MaterialTheme.colorScheme.surfaceContainerLowest)
    BoxWithConstraints(
        modifier.speakingEdge(speaking && !muted, TileShape).background(background, TileShape).clearAndSetSemantics {
            contentDescription = label
        },
    ) {
        val avatar = if (maxHeight < RoomForAvatar) SmallAvatar else Avatar
        PeerAvatar(person.peer.avatar, person.peer.name.initial, avatar, Modifier.align(Alignment.Center))
        NamePill(name, speaking = speaking && !muted, muted, Modifier.align(Alignment.BottomStart).padding(8.dp))
    }
}

@Composable
private fun NamePill(name: String, speaking: Boolean, muted: Boolean, modifier: Modifier) {
    Surface(modifier, CircleShape, color = callControlColor()) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val icon =
                when {
                    muted -> Res.drawable.ic_mic_off
                    speaking -> Res.drawable.ic_graphic_eq_filled
                    else -> null
                }
            if (icon != null) {
                Icon(painterResource(icon), contentDescription = null, Modifier.size(AppTokens.Size.iconSmall))
            }
            Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val TileShape = RoundedCornerShape(28.dp)
private val Avatar = 72.dp
private val SmallAvatar = 48.dp
private val RoomForAvatar = 136.dp
private const val TINT_ALPHA = 0.55f
