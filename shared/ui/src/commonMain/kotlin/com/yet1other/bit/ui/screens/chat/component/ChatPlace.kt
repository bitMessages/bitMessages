package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.chat.main.ChatComponent.Model
import com.yet1other.bit.feature.chat.main.ChatComponent.NoBluetooth
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_meta_join
import com.yet1other.bit.resources.groups_in_reach
import com.yet1other.bit.resources.groups_members
import com.yet1other.bit.resources.groups_open_info
import com.yet1other.bit.resources.groups_removed_title
import com.yet1other.bit.resources.ic_link_off
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.screens.groups.GroupAvatar
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/*
 * The words of a chat's kind, and nothing else (ADR-044 §11): the one place of the UI that asks for the kind. What a chat
 * can do comes with the Model, from its capabilities.
 */

/** A chat that is not with one person: Saved messages, the Live area, a group. */
internal class ChatPlace(
    val title: String,
    val avatar: @Composable () -> Unit,
    val status: String,
    val statusSpoken: String,
    val statusIcon: DrawableResource,
    /** What a tap on the title does, for a screen reader; null when it opens nothing. */
    val opens: String? = null,
    val muted: Boolean = false,
)

private val NoBluetooth.title: StringResource
    get() =
        when (this) {
            NoBluetooth.Off -> Res.string.home_bt_off_title
            NoBluetooth.NotAllowed -> Res.string.home_bt_denied_title
            NoBluetooth.LocationOff -> Res.string.home_location_off_title
        }

/** Null for a chat with a person, whose title is their name and reach. */
@Composable
internal fun chatPlace(model: Model): ChatPlace? =
    when (model.kind) {
        ChatKind.Saved -> {
            val here = stringResource(Res.string.saved_only_here)
            ChatPlace(
                stringResource(Res.string.saved_title),
                { PlaceAvatar(Res.drawable.ic_bookmark) },
                here,
                here,
                Res.drawable.ic_smartphone,
            )
        }
        ChatKind.Live -> {
            val inArea = model.inArea
            val missing = model.noBluetooth
            // Without a number, what is known: what is in the way, else only that the chat is public.
            val words =
                when {
                    missing != null -> stringResource(missing.title)
                    inArea == null -> stringResource(Res.string.live_public)
                    inArea == 0 -> stringResource(Res.string.live_out_of_range)
                    else -> null
                }
            ChatPlace(
                title = stringResource(Res.string.live_title),
                avatar = { PlaceAvatar(Res.drawable.ic_public) },
                status = words ?: pluralStringResource(Res.plurals.live_in_area, inArea ?: 0, inArea ?: 0),
                statusSpoken =
                    words ?: pluralStringResource(Res.plurals.live_in_area_description, inArea ?: 0, inArea ?: 0),
                statusIcon =
                    when {
                        missing == NoBluetooth.LocationOff -> Res.drawable.ic_location_off
                        missing != null -> Res.drawable.ic_bluetooth_disabled
                        inArea == 0 -> Res.drawable.ic_link_off
                        else -> Res.drawable.ic_radar
                    },
            )
        }
        ChatKind.Group ->
            model.group?.let { group ->
                val status =
                    stringResource(
                        Res.string.chat_meta_join,
                        pluralStringResource(Res.plurals.groups_members, group.members, group.members),
                        stringResource(Res.string.groups_in_reach, group.reachable),
                    )
                groupPlace(
                    name = group.name,
                    avatar = group.avatar,
                    // Whoever is out of the group reaches nobody in it.
                    status =
                        if (group.membership == GroupMembership.Member) status
                        else stringResource(Res.string.groups_removed_title),
                    statusIcon =
                        if (group.membership != GroupMembership.Member || group.reachable == 0) Res.drawable.ic_link_off
                        else Res.drawable.ic_radar,
                    opens =
                        if (group.membership == GroupMembership.Member) stringResource(Res.string.groups_open_info)
                        else null,
                    muted = model.peer.muted,
                )
            }
        is ChatKind.Private,
        null -> null
    }

private fun groupPlace(
    name: String,
    avatar: Avatar?,
    status: String,
    statusIcon: DrawableResource,
    opens: String? = null,
    muted: Boolean = false,
) =
    ChatPlace(
        title = name,
        avatar = { GroupAvatar(name, avatar, AvatarSize.Small) },
        status = status,
        statusSpoken = status,
        statusIcon = statusIcon,
        opens = opens,
        muted = muted,
    )

/** The title's avatar of a place: a 32 dp circle with its icon. */
@Composable
private fun PlaceAvatar(icon: DrawableResource) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.size(AvatarSize.Small).clip(CircleShape).background(colors.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.iconMedium),
        )
    }
}
