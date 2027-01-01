package com.yet1other.bit.ui.screens.chat.component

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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.chat.model.GroupEvent
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.DayLabel
import com.yet1other.bit.feature.chat.main.ChatComponent.Item
import com.yet1other.bit.feature.chat.main.ChatComponent.SystemEvent
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.groups_event_avatar
import com.yet1other.bit.resources.groups_event_call
import com.yet1other.bit.resources.groups_event_created
import com.yet1other.bit.resources.groups_event_invited
import com.yet1other.bit.resources.groups_event_joined
import com.yet1other.bit.resources.groups_event_left
import com.yet1other.bit.resources.groups_event_people
import com.yet1other.bit.resources.groups_event_removed
import com.yet1other.bit.resources.groups_event_removed_you
import com.yet1other.bit.resources.groups_event_renamed
import com.yet1other.bit.resources.groups_event_you_avatar
import com.yet1other.bit.resources.groups_event_you_call
import com.yet1other.bit.resources.groups_event_you_created
import com.yet1other.bit.resources.groups_event_you_invited
import com.yet1other.bit.resources.groups_event_you_joined
import com.yet1other.bit.resources.groups_event_you_removed
import com.yet1other.bit.resources.groups_event_you_renamed
import com.yet1other.bit.resources.ic_call
import com.yet1other.bit.resources.ic_edit
import com.yet1other.bit.resources.ic_group
import com.yet1other.bit.resources.ic_group_add
import com.yet1other.bit.resources.ic_logout
import com.yet1other.bit.resources.ic_person_add
import com.yet1other.bit.resources.ic_person_remove
import com.yet1other.bit.resources.ic_smartphone
import com.yet1other.bit.resources.saved_system_line
import com.yet1other.bit.ui.common.PeerCode
import com.yet1other.bit.ui.common.peerNameText
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** "Today": a centred heading between days, on the same pill as [FloatingDayPill]. */
@Composable
internal fun DaySeparator(day: DayLabel, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        DayPill(day, Modifier.semantics(mergeDescendants = true) { heading() })
    }
}

/** "2 new messages" in primary on a pill between two outline-variant lines, above the first unread message. */
@Composable
internal fun NewMessagesDivider(count: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.primary,
        ) {
            Text(
                text = pluralStringResource(Res.plurals.chat_new_messages, count, count),
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 240.dp).padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/**
 * A centred system line on a surface-container-high pill: "Sam went out of range at 14:20" (link_off), "Sam is nearby.
 * Sending photos and files" (radar), "You blocked Sam at 14:30" (block). A line about somebody else than the peer of
 * the chat ([name]) ends with their code. Read politely by screen readers when it appears.
 */
@Composable
internal fun SystemRow(
    event: SystemEvent,
    time: String?,
    peerName: String,
    modifier: Modifier = Modifier,
    name: PeerName? = null,
) {
    val code = name?.takeIf { it.nickname != null }?.code
    val text =
        when (event) {
            SystemEvent.WentOutOfRange ->
                time?.let { stringResource(Res.string.chat_system_out_of_range, peerName, it) }
                    ?: stringResource(Res.string.chat_system_out_of_range_now, peerName)
            SystemEvent.CameNearby -> stringResource(Res.string.chat_system_nearby, peerName)
            SystemEvent.Blocked ->
                time?.let { stringResource(Res.string.chat_system_blocked, peerName, it) }
                    ?: stringResource(Res.string.chat_system_blocked_now, peerName)
            SystemEvent.OnlyOnThisPhone -> stringResource(Res.string.saved_system_line)
            SystemEvent.PublicArea -> stringResource(Res.string.live_banner_public)
            SystemEvent.JoinedArea ->
                stringResource(Res.string.live_event_joined, name?.let { peerNameText(it) } ?: peerName)
            SystemEvent.LeftArea -> stringResource(Res.string.live_event_you_left, time.orEmpty())
        }
    val icon =
        when (event) {
            SystemEvent.WentOutOfRange -> Res.drawable.ic_link_off
            SystemEvent.CameNearby -> Res.drawable.ic_radar
            SystemEvent.Blocked -> Res.drawable.ic_block
            SystemEvent.OnlyOnThisPhone -> Res.drawable.ic_smartphone
            SystemEvent.PublicArea -> Res.drawable.ic_public
            SystemEvent.JoinedArea -> Res.drawable.ic_radar
            SystemEvent.LeftArea -> Res.drawable.ic_link_off
        }
    SystemLine(icon, text, code, modifier)
}

/**
 * "Sam invited Alex and Nino", "Sam removed you from the group": what happened to a group, by [Item.InGroup.by] or you.
 */
@Composable
internal fun GroupEventRow(event: Item.InGroup, modifier: Modifier = Modifier) {
    val by = event.by?.let { peerNameText(it) }
    val (icon, text) =
        when (val what = event.what) {
            is GroupEvent.Created ->
                Res.drawable.ic_group to
                    (by?.let { stringResource(Res.string.groups_event_created, it) }
                        ?: stringResource(Res.string.groups_event_you_created))
            is GroupEvent.Invited -> {
                val people = peopleText(what.people.map { it.name })
                Res.drawable.ic_group_add to
                    (by?.let { stringResource(Res.string.groups_event_invited, it, people) }
                        ?: stringResource(Res.string.groups_event_you_invited, people))
            }
            is GroupEvent.Removed ->
                Res.drawable.ic_person_remove to
                    when {
                        what.you -> stringResource(Res.string.groups_event_removed_you, by.orEmpty())
                        by != null ->
                            stringResource(Res.string.groups_event_removed, by, peerNameText(what.person.name))
                        else -> stringResource(Res.string.groups_event_you_removed, peerNameText(what.person.name))
                    }
            is GroupEvent.Renamed -> {
                val name = "\u2068${what.name}\u2069"
                Res.drawable.ic_edit to
                    (by?.let { stringResource(Res.string.groups_event_renamed, it, name) }
                        ?: stringResource(Res.string.groups_event_you_renamed, name))
            }
            GroupEvent.AvatarChanged ->
                Res.drawable.ic_edit to
                    (by?.let { stringResource(Res.string.groups_event_avatar, it) }
                        ?: stringResource(Res.string.groups_event_you_avatar))
            GroupEvent.Joined ->
                Res.drawable.ic_person_add to
                    (by?.let { stringResource(Res.string.groups_event_joined, it) }
                        ?: stringResource(Res.string.groups_event_you_joined))
            GroupEvent.CallStarted ->
                Res.drawable.ic_call to
                    (by?.let { stringResource(Res.string.groups_event_call, it) }
                        ?: stringResource(Res.string.groups_event_you_call))
            GroupEvent.Left -> Res.drawable.ic_logout to stringResource(Res.string.groups_event_left, by.orEmpty())
        }
    // Whose word it is counts most when somebody says it about themselves: two members may have one nickname.
    val code = event.by?.takeIf { it.nickname != null && event.what in WordsAboutThemselves }?.code
    SystemLine(icon, text, code, modifier)
}

/** "Alex, Nino" up to three people, then "Alex, Nino and 7 more". */
@Composable
private fun peopleText(people: List<PeerName>): String {
    val names = people.take(NamesInLine).map { peerNameText(it) }
    if (people.size <= NamesInLine) return names.joinToString(", ")
    val more = people.size - 2
    return pluralStringResource(Res.plurals.groups_event_people, more, names[0], names[1], more)
}

private const val NamesInLine = 3
private val WordsAboutThemselves = setOf(GroupEvent.Joined, GroupEvent.Left, GroupEvent.CallStarted)

@Composable
private fun SystemLine(icon: DrawableResource, text: String, code: String?, modifier: Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            // A pill for one line; a long name takes more.
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier.clearAndSetSemantics {
                    contentDescription = if (code != null) spokenLine(text, code) else text
                    liveRegion = LiveRegionMode.Polite
                },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    modifier = Modifier.size(AppTokens.Size.iconMedium),
                )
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
 * Telegram's floating date: the day of the topmost visible message on a surface-container-high pill, shown under the
 * top bar while the list scrolls. Hidden from screen readers: the day separators in the list say it.
 */
@Composable
internal fun FloatingDayPill(day: DayLabel, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        DayPill(day, Modifier.clearAndSetSemantics {}, elevation = AppTokens.Elevation.level1)
    }
}

/** The pill keeps the day readable on every chat background. */
@Composable
private fun DayPill(day: DayLabel, modifier: Modifier, elevation: Dp = AppTokens.Elevation.level0) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shadowElevation = elevation,
        modifier = modifier,
    ) {
        Text(
            text = dayLabelText(day),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}
