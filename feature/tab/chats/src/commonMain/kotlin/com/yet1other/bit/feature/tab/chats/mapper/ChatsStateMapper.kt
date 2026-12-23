package com.yet1other.bit.feature.tab.chats.mapper

import com.yet1other.bit.domain.chat.ChatKind
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.chat.DeliveryStatus
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.feature.tab.chats.ChatsComponent
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Bluetooth
import com.yet1other.bit.feature.tab.chats.ChatsComponent.ChatAction
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Empty
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Section
import com.yet1other.bit.feature.tab.chats.ChatsComponent.SectionKind
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Time
import com.yet1other.bit.feature.tab.chats.sheet.network.NetworkSheetComponent
import com.yet1other.bit.feature.tab.chats.store.ChatsStore
import com.yet1other.bit.feature.tab.chats.store.listedFor
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration
import kotlin.time.Instant

/** What a Home row can do (C2). Delete chat and its Undo come later (they touch the Outbox and the known-peer rule). */
internal val HomeActions = setOf(ChatAction.Pin, ChatAction.Mute, ChatAction.Archive)

/**
 * Saved messages in "On this phone" (C16), pinned chats in "Pinned", the other private chats in "Private", the Archived
 * row and the Live area row (M3); no groups yet. Pinned and Private are newest activity first. Archived chats are on
 * the Archived page, and a search finds them too. [now] places the row times (clock today, weekday this week, else the
 * date). The empty state is about private chats: Saved messages is always there, and the Archived row says where the
 * others went.
 */
internal fun ChatsStore.State.toModel(zone: TimeZone, now: Instant): ChatsComponent.Model {
    val listed = chats.filter { it.listedFor(query) && it.matches(query) }.sortedByDescending { it.lastActivity }
    val (pinned, private) = listed.partition { it.pinned && !it.archived }
    val savedRow = saved?.takeIf { it.matches(query) }?.toRow(zone, now)
    val archivedCount = chats.count { it.archived }.takeIf { it > 0 && query.isBlank() }
    return ChatsComponent.Model(
        query = query,
        network = ChatsComponent.NetworkChip(bluetooth = permission.toBluetooth(), inArea = inArea()),
        liveArea = liveInArea?.let(ChatsComponent::LiveArea),
        sections = listOfNotNull(
            savedRow?.let { Section(SectionKind.OnThisPhone, listOf(it), count = 1, collapsible = false, expanded = true) },
            section(SectionKind.Pinned, pinned.map { it.toRow(zone, now) }),
            section(SectionKind.Private, private.map { it.toRow(zone, now) }),
        ),
        archived = archivedCount,
        archivedUnread = if (archivedCount == null) 0 else chats.filter { it.archived }.sumOf { it.unread },
        empty = when {
            archivedCount != null -> null
            chats.isEmpty() && query.isBlank() -> Empty.NoChats
            listed.isEmpty() && savedRow == null -> if (chats.isEmpty()) Empty.NoChats else Empty.NoResults
            else -> null
        },
        selection = selection.takeIf { it.isNotEmpty() }?.let(ChatsComponent::Selection),
        actions = HomeActions,
        fab = emptyList(),
        snackbar = null,
    )
}

private fun section(kind: SectionKind, rows: List<ChatsComponent.Row>): Section? =
    rows.takeIf { it.isNotEmpty() }?.let { Section(kind, it, count = it.size, collapsible = false, expanded = true) }

/** The network sheet: in M2 every peer in the area is 1 hop away, and there are no network settings yet. */
internal fun ChatsStore.State.toNetworkSheetModel(): NetworkSheetComponent.Model {
    val inArea = inArea()
    return NetworkSheetComponent.Model(
        inArea = inArea,
        nearby = inArea,
        viaHops = null,
        bluetooth = permission.toBluetooth(),
        fastTransfer = null,
        battery = null,
        canOpenNetworkSettings = false,
    )
}

/** Peers in the area: a private chat exists for every proven peer, and M2 reaches only direct (1 hop) peers. */
private fun ChatsStore.State.inArea(): Int? =
    if (permission == BluetoothPermission.Granted) chats.count { it.nearby } else null

/**
 * The adapter switch is not in the domain yet, so [Bluetooth.Off] never comes from here. Before the user answers the
 * prompt the mesh cannot run, which the chip draws like a refusal.
 */
private fun BluetoothPermission.toBluetooth(): Bluetooth =
    when (this) {
        BluetoothPermission.Granted -> Bluetooth.On
        BluetoothPermission.NotAsked, BluetoothPermission.Denied -> Bluetooth.NotAllowed
        BluetoothPermission.LocationOff -> Bluetooth.LocationOff
    }

/** Case-insensitive, on the name and the last message. A blank query matches every chat. */
private fun ChatSummary.matches(query: String): Boolean {
    val needle = query.trim()
    if (needle.isEmpty()) return true
    return peerCode.contains(needle, ignoreCase = true) ||
        lastMessage?.text?.contains(needle, ignoreCase = true) == true
}

/** The note text only: the row's name is the UI's ("Saved messages"), so a search for it finds nothing here. */
private fun SavedSummary.matches(query: String): Boolean {
    val needle = query.trim()
    return needle.isEmpty() || lastText?.contains(needle, ignoreCase = true) == true
}

private fun SavedSummary.toRow(zone: TimeZone, now: Instant) = ChatsComponent.Row(
    id = id,
    name = "",
    initials = "",
    colorIndex = null,
    kind = ChatKind.Saved,
    reach = ChatsComponent.Reach.OnThisPhone,
    pinned = false,
    muted = false,
    unread = 0,
    preview = lastText?.let { ChatsComponent.Preview.Message(text = it, mine = true, sender = null, status = null, voice = lastVoice?.let(::voiceLength)) },
    time = lastActivity.toTime(zone, now),
)

internal fun ChatSummary.toRow(zone: TimeZone, now: Instant) = ChatsComponent.Row(
    id = id,
    name = peerCode,
    initials = peerCode.take(1),
    colorIndex = peerColorIndex(peerCode),
    kind = ChatKind.Private(peerCode),
    reach = if (nearby) ChatsComponent.Reach.Nearby else ChatsComponent.Reach.OutOfRange,
    pinned = pinned,
    muted = muted,
    unread = unread,
    preview = lastMessage?.let {
        ChatsComponent.Preview.Message(
            text = it.text,
            mine = it.mine,
            sender = null,
            status = it.status?.toStatus(),
            voice = it.voice?.let(::voiceLength),
            needsUpdate = it.needsUpdate,
        )
    },
    time = (lastMessage?.at ?: lastActivity).toTime(zone, now),
)

/** "0:12": a voice note's length, whole seconds rounded up so a short note never reads 0:00. */
internal fun voiceLength(length: Duration): String {
    val seconds = (length.inWholeMilliseconds + 999) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/**
 * The identity colour is the first fingerprint byte mod 8 (Identity.kt). The peer code is the first two bytes of the
 * peer id in hex, and the peer id starts with the fingerprint, so its first byte is the same.
 */
private fun peerColorIndex(peerCode: String): Int? = peerCode.take(2).toIntOrNull(16)?.mod(8)

private fun DeliveryStatus.toStatus(): ChatsComponent.Status =
    when (this) {
        DeliveryStatus.Queued -> ChatsComponent.Status.Queued
        DeliveryStatus.Sending -> ChatsComponent.Status.Sending
        DeliveryStatus.Sent -> ChatsComponent.Status.Sent
        DeliveryStatus.Delivered -> ChatsComponent.Status.Delivered
        DeliveryStatus.Read -> ChatsComponent.Status.Read
        DeliveryStatus.Failed -> ChatsComponent.Status.Failed
    }

private fun Instant.toTime(zone: TimeZone, now: Instant): Time {
    val at = toLocalDateTime(zone)
    val days = at.date.daysUntil(now.toLocalDateTime(zone).date)
    return when {
        days <= 0 -> Time.Today("${at.hour.toString().padStart(2, '0')}:${at.minute.toString().padStart(2, '0')}")
        days < 7 -> Time.ThisWeek(at.date.dayOfWeek)
        else -> Time.Earlier(at.date)
    }
}
