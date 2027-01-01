package com.yet1other.bit.feature.tab.chats.main.mapper

import com.yet1other.bit.domain.call.OngoingCall
import com.yet1other.bit.domain.chat.model.ChatDraft
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.chat.model.LastMessage
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.avatarInitial
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Bluetooth
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.ChatAction
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Empty
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Time
import com.yet1other.bit.feature.tab.chats.main.store.ChatsStore
import com.yet1other.bit.feature.tab.chats.main.store.listedFor
import com.yet1other.bit.feature.tab.chats.main.store.nearbyIds
import com.yet1other.bit.feature.tab.chats.sheet.network.NetworkSheetComponent
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime

/** What a Home row can do (C2). Delete chat and its Undo come later (they touch the Outbox and the known-peer rule). */
internal val HomeActions = setOf(ChatAction.Pin, ChatAction.Mute, ChatAction.Archive, ChatAction.Leave)

/**
 * One flat list: Saved messages (C16) and the pinned chats, then the other chats, each newest activity first, with the
 * Live area row (M3) above and the Archived row below. Archived chats are on the Archived page, and a search finds them
 * too. [now] places the row times (clock today, weekday this week, else the date). The empty state is about private
 * chats and groups: Saved messages is always there, and the Archived row says where the others went.
 */
internal fun ChatsStore.State.toModel(zone: TimeZone, now: Instant): ChatsComponent.Model {
    val listed = chats.filter { it.listedFor(query) && it.matches(query) }.sortedByDescending { it.lastActivity }
    val (pinned, others) = listed.partition { it.pinned && !it.archived }
    val savedNote = saved?.takeIf { it.matches(query) }
    // A search finds a chat by its message, so its rows show the message.
    val shown = if (query.isBlank()) drafts else emptyMap()
    // Saved messages is always pinned: it stands among the pinned chats by its own last activity.
    val top =
        pinned.map {
            it.lastActivity to it.toRow(zone, now, typing = it.id in typing, draft = shown[it.id], isInCall(it))
        } + listOfNotNull(savedNote?.let { it.lastActivity to it.toRow(zone, now, draft = shown[it.id]) })
    val archivedCount = chats.count { it.archived }.takeIf { it > 0 && query.isBlank() }
    return ChatsComponent.Model(
        query = query,
        network = ChatsComponent.NetworkChip(bluetooth = bluetooth(), inArea = inArea()),
        checkClock = bluetooth() == Bluetooth.On && area?.clockDiffers == true,
        liveArea =
            area?.let { live -> ChatsComponent.LiveArea(live.inArea.takeIf { it > 0 || live.bluetoothOn == true }) },
        rows =
            top.sortedByDescending { (at, _) -> at }.map { (_, row) -> row } +
                others.map { it.toRow(zone, now, typing = it.id in typing, draft = shown[it.id], isInCall(it)) },
        archived = archivedCount,
        archivedUnread = if (archivedCount == null) 0 else chats.filter { it.archived }.sumOf { it.unread },
        empty =
            when {
                archivedCount != null -> null
                chats.isEmpty() && query.isBlank() -> Empty.NoChats
                listed.isEmpty() && savedNote == null -> if (chats.isEmpty()) Empty.NoChats else Empty.NoResults
                else -> null
            },
        selection = selection.takeIf { it.isNotEmpty() }?.let(ChatsComponent::Selection),
        actions = HomeActions,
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
        bluetooth = bluetooth(),
        fastTransfer = null,
        battery = null,
        canOpenNetworkSettings = false,
    )
}

/**
 * Peers in the area, no groups: a private chat exists for every proven peer, and M2 reaches only direct (1 hop) peers.
 * A 0 means that nobody is there only when the phone has said that Bluetooth is on; until then the number is not known.
 */
private fun ChatsStore.State.inArea(): Int? =
    if (bluetooth() == Bluetooth.On) chats.nearbyIds().size.takeIf { it > 0 || area?.bluetoothOn == true } else null

/**
 * The permission first: without it nobody can say whether Bluetooth is on. Before the user answers the prompt the mesh
 * cannot run, which the chip draws like a refusal. While the switch is not known nothing is reported as off.
 */
private fun ChatsStore.State.bluetooth(): Bluetooth =
    when (permission) {
        BluetoothPermission.Granted -> if (area?.bluetoothOn == false) Bluetooth.Off else Bluetooth.On
        BluetoothPermission.NotAsked,
        BluetoothPermission.Denied -> Bluetooth.NotAllowed
        BluetoothPermission.LocationOff -> Bluetooth.LocationOff
    }

/**
 * Case-insensitive, on the name of the group or the nickname, the code (also typed as "#3F2A") and the last message,
 * the name of a file too. A blank query matches every chat.
 */
private fun ChatSummary.matches(query: String): Boolean {
    val needle = query.trim()
    if (needle.isEmpty()) return true
    return group?.name?.contains(needle, ignoreCase = true) == true ||
        peerName.nickname?.contains(needle, ignoreCase = true) == true ||
        group == null && peerName.code.contains(needle.codeQuery(), ignoreCase = true) ||
        lastMessage?.text?.contains(needle, ignoreCase = true) == true ||
        lastMessage?.file?.contains(needle, ignoreCase = true) == true
}

/** The screen shows the code as "#3F2A". A lone "#" finds nobody by code. */
private fun String.codeQuery(): String = if (length > 1) removePrefix("#") else this

/** The note text only: the row's name is the UI's ("Saved messages"), so a search for it finds nothing here. */
private fun SavedSummary.matches(query: String): Boolean {
    val needle = query.trim()
    return needle.isEmpty() ||
        lastText?.contains(needle, ignoreCase = true) == true ||
        lastFile?.contains(needle, ignoreCase = true) == true
}

private fun SavedSummary.toRow(zone: TimeZone, now: Instant, draft: ChatDraft?) =
    ChatsComponent.Row(
        id = id,
        name = "",
        initials = "",
        colorIndex = null,
        kind = ChatKind.Saved,
        reach = ChatsComponent.Reach.OnThisPhone,
        pinned = true,
        muted = false,
        unread = 0,
        preview =
            lastText?.let {
                ChatsComponent.Preview.Message(
                    text = it,
                    mine = true,
                    sender = null,
                    status = null,
                    voice = lastVoice?.let(::voiceLength),
                    photo = lastPhoto,
                    file = lastFile,
                )
            },
        time = lastActivity.toTime(zone, now),
        draft = draft?.line(),
    )

/** [inCall]: with this chat, now. It stands above a draft and everything else the row could say. */
internal fun ChatSummary.toRow(
    zone: TimeZone,
    now: Instant,
    typing: Boolean,
    draft: ChatDraft?,
    inCall: Boolean = false,
): ChatsComponent.Row {
    val row = group?.let { groupRow(it, zone, now, draft) } ?: peerRow(zone, now, typing, draft)
    return if (inCall) row.copy(preview = ChatsComponent.Preview.InCall, draft = null, typing = false) else row
}

private fun ChatsStore.State.isInCall(chat: ChatSummary): Boolean =
    when (val with = inCallWith) {
        is OngoingCall.With.Person -> chat.peer?.id == with.peer
        is OngoingCall.With.Group -> chat.id == with.chat
        OngoingCall.With.Live,
        null -> false
    }

private fun ChatSummary.groupRow(group: GroupSummary, zone: TimeZone, now: Instant, draft: ChatDraft?) =
    ChatsComponent.Row(
        id = id,
        name = group.name,
        initials = avatarInitial(group.name),
        colorIndex = null,
        avatar = group.avatar,
        kind = ChatKind.Group,
        reach = if (nearby) ChatsComponent.Reach.Nearby else ChatsComponent.Reach.OutOfRange,
        pinned = pinned,
        muted = muted,
        unread = unread,
        preview =
            if (group.membership == GroupMembership.Invited)
                group.inviter?.let { ChatsComponent.Preview.Invitation(it.name) }
            else lastMessage?.toPreview(),
        time = (lastMessage?.at ?: lastActivity).toTime(zone, now),
        draft = draft?.takeIf { unread == 0 && group.membership == GroupMembership.Member }?.line(),
        membership = group.membership,
    )

private fun ChatSummary.peerRow(zone: TimeZone, now: Instant, typing: Boolean, draft: ChatDraft?) =
    ChatsComponent.Row(
        id = id,
        name = peerName.nickname ?: peerName.code,
        initials = peerName.initial,
        colorIndex = peerColorIndex(peerCode),
        kind = ChatKind.Private(peerCode),
        reach = if (nearby && !blocked) ChatsComponent.Reach.Nearby else ChatsComponent.Reach.OutOfRange,
        pinned = pinned,
        muted = muted,
        unread = unread,
        preview = lastCall?.let(ChatsComponent.Preview::Call) ?: lastMessage?.toPreview(),
        time = (lastCall?.at ?: lastMessage?.at ?: lastActivity).toTime(zone, now),
        peer = peerName,
        avatar = peer?.avatar,
        typing = typing && !blocked,
        draft = draft?.takeIf { unread == 0 && !blocked }?.line(),
        blocked = blocked,
        verified = peer?.verified == true && !blocked,
    )

private fun LastMessage.toPreview() =
    ChatsComponent.Preview.Message(
        text = text,
        mine = mine,
        sender = author?.takeUnless { mine }?.name?.let { it.nickname ?: it.code },
        status = status?.toStatus(),
        voice = voice?.let(::voiceLength),
        needsUpdate = needsUpdate,
        photo = photo,
        file = file,
    )

/** The row has one line for it. Null for a draft that is a reply without a text yet. */
private fun ChatDraft.line(): String? = text.trim().replace(LineBreaks, " ").ifEmpty { null }

private val LineBreaks = Regex("\\s*\\n\\s*")

private val ChatSummary.blocked: Boolean
    get() = peer?.blocked == true

private val ChatSummary.peerName: PeerName
    get() = peer?.name ?: PeerName(nickname = null, code = peerCode)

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
