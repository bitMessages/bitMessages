package com.yet1other.bit.feature.tab.chats.mapper

import com.yet1other.bit.domain.assistant.ModelState
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.chat.DeliveryStatus
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.feature.tab.chats.ChatsComponent
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Bluetooth
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Empty
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Section
import com.yet1other.bit.feature.tab.chats.ChatsComponent.SectionKind
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Time
import com.yet1other.bit.feature.tab.chats.sheet.network.NetworkSheetComponent
import com.yet1other.bit.feature.tab.chats.store.ChatsStore
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * Private chats in one "Private" section and the Live area row (M3); no pin, mute, archive or groups. [now] places the row
 * times (clock today, weekday this week, else the date).
 */
internal fun ChatsStore.State.toModel(zone: TimeZone, now: Instant): ChatsComponent.Model {
    val rows = chats.filter { it.matches(query) }.map { it.toRow(zone, now) }
    return ChatsComponent.Model(
        query = query,
        network = ChatsComponent.NetworkChip(bluetooth = permission.toBluetooth(), inArea = inArea()),
        liveArea = liveInArea?.let(ChatsComponent::LiveArea),
        assistant = assistantRow(),
        sections = if (rows.isEmpty()) {
            emptyList()
        } else {
            listOf(Section(SectionKind.Private, rows, count = rows.size, collapsible = false, expanded = true))
        },
        archived = null,
        empty = when {
            chats.isEmpty() -> Empty.NoChats
            rows.isEmpty() -> Empty.NoResults
            else -> null
        },
        selection = null,
        actions = emptySet(),
        fab = emptyList(),
        snackbar = null,
    )
}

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

private fun ChatSummary.toRow(zone: TimeZone, now: Instant) = ChatsComponent.Row(
    id = id,
    name = peerCode,
    initials = peerCode.take(1),
    colorIndex = peerColorIndex(peerCode),
    group = false,
    reach = if (nearby) ChatsComponent.Reach.Nearby else ChatsComponent.Reach.OutOfRange,
    pinned = false,
    muted = false,
    // ChatSummary has no unread count yet (the chat table has one; see the report).
    unread = 0,
    preview = lastMessage?.let {
        ChatsComponent.Preview.Message(text = it.text, mine = it.mine, sender = null, status = it.status?.toStatus())
    },
    time = (lastMessage?.at ?: lastActivity).toTime(zone, now),
)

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

/** Shown while it is turned on, not while searching; a phone without the model still shows it, as unavailable. */
private fun ChatsStore.State.assistantRow(): ChatsComponent.AssistantRow? {
    if (!assistantOn || query.isNotBlank()) return null
    val status = when (assistantState) {
        ModelState.Ready -> ChatsComponent.AssistantStatus.Ready
        ModelState.Checking, is ModelState.Preparing -> ChatsComponent.AssistantStatus.Preparing
        is ModelState.Unavailable -> ChatsComponent.AssistantStatus.Unavailable
    }
    return ChatsComponent.AssistantRow(assistantModel, status)
}
