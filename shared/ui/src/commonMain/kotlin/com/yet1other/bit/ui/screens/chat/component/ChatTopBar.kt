package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.call.CallReach
import com.yet1other.bit.feature.chat.main.ChatComponent.Peer
import com.yet1other.bit.feature.chat.main.ChatComponent.Reach
import com.yet1other.bit.feature.chat.main.ChatComponent.Selection
import com.yet1other.bit.feature.chat.main.ChatComponent.SelectionAction
import com.yet1other.bit.feature.chat.main.ChatComponent.Transport
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.CallReachButton
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.FloatingBarDefaults
import com.yet1other.bit.ui.common.FloatingTitlePill
import com.yet1other.bit.ui.common.FloatingTitlePillDefaults
import com.yet1other.bit.ui.common.FloatingTopBar
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.common.isApplePlatform
import com.yet1other.bit.ui.common.isHugeText
import com.yet1other.bit.ui.common.peerNameSpoken
import com.yet1other.bit.ui.common.peerNameText
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The chat's floating top bar: Back (when [showBack]; the two-pane layout has none), the title pill (32 dp avatar, name
 * with verified / favourite / muted icons, then reach · transport · lock) and More options. At large text the status
 * line may take a second line, and the pill grows; at the largest the transport drops. Screen readers hear the pill as
 * one button: "Sam K., verified, favorite. Nearby. Fast transfer. End-to-end encrypted." [moreMenu] is drawn in the Box
 * that holds More, so a DropdownMenu there (ChatMenu) opens under the button. While the peer is [typing], "typing…"
 * stands in place of the reach text. For a [place] (Saved messages, the Live area, a group) the pill has its avatar,
 * title and status, and it opens what [ChatPlace.opens] says. More is there when it has something to offer
 * ([showMore]), and the phone when somebody can be called at all ([call]).
 */
@Composable
internal fun ChatTopBar(
    peer: Peer,
    reach: Reach,
    transport: Transport?,
    showBack: Boolean,
    onBackClick: () -> Unit,
    onTitleClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    moreMenu: @Composable () -> Unit = {},
    typing: Boolean = false,
    place: ChatPlace? = null,
    showMore: Boolean = true,
    call: CallReach = CallReach.Off,
    onCallClick: () -> Unit = {},
) {
    // The peer typing takes the reach text's place; the reach icon stays.
    val reachLine = if (typing) stringResource(Res.string.chat_typing) else reachText(reach)
    val transportLine = transport?.let { transportText(it) }
    val encrypted = stringResource(Res.string.chat_encrypted)
    val nameLine =
        listOfNotNull(
                peerNameSpoken(peer.name),
                if (peer.verified) stringResource(Res.string.chat_header_verified) else null,
                if (peer.favorite) stringResource(Res.string.chat_header_favorite) else null,
            )
            .joinToString(", ")
    val muted = if (peer.muted) stringResource(Res.string.chat_header_muted) else null
    val label =
        if (place != null)
            spokenLine(
                place.title,
                stringResource(Res.string.chat_header_muted).takeIf { place.muted },
                place.statusSpoken,
            )
        else spokenLine(nameLine, muted, reachLine, transportLine, encrypted)
    val hugeText = isHugeText
    FloatingTopBar(
        modifier = modifier,
        navigationIcon =
            if (showBack) {
                {
                    CircleIconButton(
                        painter = painterResource(Res.drawable.ic_arrow_back),
                        contentDescription = stringResource(Res.string.chat_back_to_chats),
                        onClick = onBackClick,
                    )
                }
            } else {
                null
            },
        actions = {
            if (call != CallReach.Off) CallReachButton(call, stringResource(Res.string.call_button), onCallClick)
            if (showMore)
                Box {
                    CircleIconButton(
                        painter = painterResource(Res.drawable.ic_more_vert),
                        contentDescription = stringResource(Res.string.common_more_options),
                        onClick = onMoreClick,
                    )
                    moreMenu()
                }
        },
        title = title@{
                if (place != null) {
                    FloatingTitlePill(
                        title = place.title,
                        modifier = Modifier.semantics { heading() },
                        contentDescription = label,
                        avatar = place.avatar,
                        onClick = onTitleClick.takeIf { place.opens != null },
                        onClickLabel = place.opens,
                        titleIcons =
                            if (place.muted)
                                ({
                                    FloatingTitlePillDefaults.TitleIcon(
                                        painterResource(Res.drawable.ic_notifications_off),
                                    )
                                })
                            else null,
                        status = {
                            FloatingTitlePillDefaults.StatusIcon(
                                painterResource(place.statusIcon),
                                Modifier.align(Alignment.CenterVertically),
                            )
                            FloatingTitlePillDefaults.StatusText(place.status)
                        },
                    )
                    return@title
                }
                FloatingTitlePill(
                    title = peerNameText(peer.name),
                    titleContent = { style -> PeerNameLine(peer.name, style, Modifier.weight(1f, fill = false)) },
                    onClick = onTitleClick,
                    onClickLabel = stringResource(Res.string.chat_open_profile),
                    contentDescription = label,
                    avatar = { PeerAvatar(peer.avatar, peer.initial, peer.colorIndex, AvatarSize.Small) },
                    titleIcons =
                        if (peer.verified || peer.favorite || peer.muted) {
                            {
                                if (peer.verified)
                                    FloatingTitlePillDefaults.TitleIcon(
                                        painterResource(Res.drawable.ic_verified_filled),
                                    )
                                if (peer.favorite)
                                    FloatingTitlePillDefaults.TitleIcon(painterResource(Res.drawable.ic_star_filled))
                                if (peer.muted)
                                    FloatingTitlePillDefaults.TitleIcon(
                                        painterResource(Res.drawable.ic_notifications_off),
                                    )
                            }
                        } else {
                            null
                        },
                    status = {
                        FloatingTitlePillDefaults.StatusIcon(
                            painterResource(reachIcon(reach)),
                            Modifier.align(Alignment.CenterVertically),
                        )
                        FloatingTitlePillDefaults.StatusText(reachLine)
                        if (transport != null && !hugeText) {
                            FloatingTitlePillDefaults.Separator()
                            FloatingTitlePillDefaults.StatusIcon(
                                painterResource(transportIcon(transport)),
                                Modifier.align(Alignment.CenterVertically),
                            )
                        }
                        FloatingTitlePillDefaults.Separator()
                        FloatingTitlePillDefaults.StatusIcon(
                            painterResource(Res.drawable.ic_lock),
                            Modifier.align(Alignment.CenterVertically),
                        )
                    },
                )
            },
    )
}

/**
 * Selection mode's bar in place of the top bar: Cancel selection, the static "2 selected" pill (a heading, announced
 * when it changes; only the number where the words have no room) and one tonal circle per action the Model offers
 * (Copy, Edit, Forward, Delete on this phone).
 */
@Composable
internal fun SelectionBar(
    selection: Selection,
    onCancelClick: () -> Unit,
    onActionClick: (SelectionAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = pluralStringResource(Res.plurals.chat_selected, selection.count, selection.count)
    FloatingTopBar(
        modifier = modifier,
        navigationIcon = {
            CircleIconButton(
                painter = painterResource(Res.drawable.ic_close),
                contentDescription = stringResource(Res.string.chat_cancel_selection),
                onClick = onCancelClick,
            )
        },
        actions = {
            selection.actions.forEach { action ->
                val (icon, text) =
                    when (action) {
                        SelectionAction.Copy -> Res.drawable.ic_content_copy to Res.string.chat_copy
                        SelectionAction.Edit -> Res.drawable.ic_edit to Res.string.chat_edit
                        SelectionAction.Forward -> Res.drawable.ic_forward to Res.string.chat_forward
                        SelectionAction.Delete -> Res.drawable.ic_delete to Res.string.chat_delete_on_phone
                    }
                CircleIconButton(
                    painter = painterResource(icon),
                    contentDescription = stringResource(text),
                    onClick = { onActionClick(action) },
                )
            }
        },
        title = {
            FloatingTitlePill(
                title = title,
                titleContent = { style ->
                    val measurer = rememberTextMeasurer()
                    BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                        val room = constraints.maxWidth
                        val fits =
                            remember(title, style, room, measurer) {
                                measurer.measure(title, style, softWrap = false, maxLines = 1).size.width <= room
                            }
                        Text(
                            if (fits) title else selection.count.toString(),
                            style = style,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                },
                modifier =
                    Modifier.semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    },
            )
        },
    )
}

/** "No peers nearby": a filled card under the top bar (radar, title, platform line). Read once as text. */
@Composable
internal fun NoPeersBanner(modifier: Modifier = Modifier) {
    val title = stringResource(Res.string.chat_no_peers_title)
    val body = stringResource(if (isApplePlatform) Res.string.chat_no_peers_ios else Res.string.chat_no_peers_android)
    Card(
        modifier =
            modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).clearAndSetSemantics {
                contentDescription = spokenLine(title, body)
            },
        colors = CardDefaults.cardColors(containerColor = FloatingBarDefaults.containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = FloatingBarDefaults.ShadowElevation),
        border = FloatingBarDefaults.border(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                painterResource(Res.drawable.ic_radar),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
