package com.yet1other.bit.ui.screens.chat.component

import com.yet1other.bit.resources.saved_system_line
import com.yet1other.bit.resources.ic_smartphone
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.chat.ChatComponent.SystemEvent
import com.yet1other.bit.feature.chat.DayLabel
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.common.PeerCode
import com.yet1other.bit.ui.common.peerNameText
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** "Today": a centred label-medium heading between days. */
@Composable
internal fun DaySeparator(day: DayLabel, modifier: Modifier = Modifier) {
    Text(
        text = dayLabelText(day),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .semantics { heading() },
    )
}

/** "2 new messages" in primary between two outline-variant lines, above the first unread message. */
@Composable
internal fun NewMessagesDivider(count: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = pluralStringResource(Res.plurals.chat_new_messages, count, count),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 240.dp),
        )
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/**
 * A centred system line on a surface-container-high pill: "Sam went out of range at 14:20" (link_off),
 * "Sam is nearby. Sending photos and files" (radar), "You blocked Sam at 14:30" (block). A line about somebody else than the peer
 * of the chat ([name]) ends with their code. Read politely by
 * screen readers when it appears.
 */
@Composable
internal fun SystemRow(event: SystemEvent, time: String?, peerName: String, modifier: Modifier = Modifier, name: PeerName? = null) {
    val code = name?.takeIf { it.nickname != null }?.code
    val text = when (event) {
        SystemEvent.WentOutOfRange ->
            time?.let { stringResource(Res.string.chat_system_out_of_range, peerName, it) }
                ?: stringResource(Res.string.chat_system_out_of_range_now, peerName)
        SystemEvent.CameNearby -> stringResource(Res.string.chat_system_nearby, peerName)
        SystemEvent.Blocked ->
            time?.let { stringResource(Res.string.chat_system_blocked, peerName, it) }
                ?: stringResource(Res.string.chat_system_blocked_now, peerName)
        SystemEvent.OnlyOnThisPhone -> stringResource(Res.string.saved_system_line)
        SystemEvent.PublicArea -> stringResource(Res.string.live_banner_public)
        SystemEvent.JoinedArea -> stringResource(Res.string.live_event_joined, name?.let { peerNameText(it) } ?: peerName)
        SystemEvent.LeftArea -> stringResource(Res.string.live_event_you_left, time.orEmpty())
    }
    val icon = when (event) {
        SystemEvent.WentOutOfRange -> Res.drawable.ic_link_off
        SystemEvent.CameNearby -> Res.drawable.ic_radar
        SystemEvent.Blocked -> Res.drawable.ic_block
        SystemEvent.OnlyOnThisPhone -> Res.drawable.ic_smartphone
        SystemEvent.PublicArea -> Res.drawable.ic_public
        SystemEvent.JoinedArea -> Res.drawable.ic_radar
        SystemEvent.LeftArea -> Res.drawable.ic_link_off
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clearAndSetSemantics {
                contentDescription = if (code != null) spokenLine(text, code) else text
                liveRegion = LiveRegionMode.Polite
            },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(AppTokens.Size.iconMedium))
                Text(
                    text,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (code != null) PeerCode(code)
            }
        }
    }
}

/**
 * Telegram's floating date: the day of the topmost visible message on a surface-container-high pill, shown
 * under the top bar while the list scrolls. Hidden from screen readers: the day separators in the list say it.
 */
@Composable
internal fun FloatingDayPill(day: DayLabel, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shadowElevation = AppTokens.Elevation.level1,
            modifier = Modifier.clearAndSetSemantics { },
        ) {
            Text(
                text = dayLabelText(day),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}
