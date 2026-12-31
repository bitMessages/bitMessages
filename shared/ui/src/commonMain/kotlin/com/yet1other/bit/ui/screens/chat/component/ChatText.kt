package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.runtime.Composable
import com.yet1other.bit.domain.chat.model.FileState
import com.yet1other.bit.feature.chat.DayLabel
import com.yet1other.bit.feature.chat.MessageStatus
import com.yet1other.bit.feature.chat.QuickReaction
import com.yet1other.bit.feature.chat.main.ChatComponent.Body
import com.yet1other.bit.feature.chat.main.ChatComponent.FileTap
import com.yet1other.bit.feature.chat.main.ChatComponent.Reach
import com.yet1other.bit.feature.chat.main.ChatComponent.Transport
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.chat_removed
import com.yet1other.bit.ui.common.fileText
import com.yet1other.bit.ui.common.photoText
import kotlin.math.roundToLong
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/*
 * Words the chat screen builds from the Model: names, sizes, days, statuses and the short summary of a body
 * (quotes, reply preview, screen reader labels). Formatting lives in the UI because it follows the app language.
 */

/** "840 KB", "2.4 MB", "18 MB" (decimal units, one decimal below 10). */
@Composable
internal fun bytesText(bytes: Long): String {
    val unit = SizeUnit.of(bytes)
    return stringResource(unit.label, sizeNumber(bytes, unit))
}

/** [bytesText] outside a composition, for a snackbar. */
internal suspend fun bytesString(bytes: Long): String {
    val unit = SizeUnit.of(bytes)
    return getString(unit.label, sizeNumber(bytes, unit, getString(Res.string.chat_size_decimal)))
}

/**
 * What the bubble of a file says after its size, and what a screen reader says; null while it moves
 * ([fileProgressText]).
 */
@Composable
internal fun fileStateText(body: Body.File, mine: Boolean, peerName: String): String? {
    val again = body.tap == FileTap.Download
    return when (body.state) {
        null,
        FileState.Transferring -> null
        FileState.Offered ->
            if (mine) stringResource(Res.string.file_waits_accept, peerName)
            else stringResource(Res.string.file_tap_download)
        FileState.WaitingNearby ->
            stringResource(if (mine) Res.string.file_waits_phone else Res.string.file_continues_near, peerName)
        FileState.NoSpace -> stringResource(Res.string.file_no_space)
        FileState.Complete -> if (body.tap == FileTap.Open) stringResource(Res.string.file_tap_open) else null
        FileState.Cancelled -> stringResource(if (again) Res.string.file_cancelled_again else Res.string.file_cancelled)
        FileState.Expired -> stringResource(if (mine) Res.string.file_offer_ended else Res.string.file_gone)
        FileState.Removed -> stringResource(Res.string.chat_removed)
        FileState.Broken -> stringResource(if (again) Res.string.file_broken_again else Res.string.file_broken)
    }
}

/**
 * "Downloading, 40 percent" for a screen reader, which would speak at every part: so in steps of ten. Null when the
 * file does not move.
 */
@Composable
internal fun fileProgressText(body: Body.File, mine: Boolean): String? {
    val transfer = body.transfer?.takeIf { body.state == FileState.Transferring } ?: return null
    val percent = (transfer.progress * 10).toInt() * 10
    return stringResource(if (mine) Res.string.file_sending else Res.string.file_downloading, percent)
}

/** "7.6 of 18 MB": the done part in the unit of the total. */
@Composable
internal fun bytesOfText(done: Long, total: Long): String {
    val unit = SizeUnit.of(total)
    return stringResource(
        Res.string.chat_size_of,
        sizeNumber(done, unit),
        stringResource(unit.label, sizeNumber(total, unit)),
    )
}

@Composable
private fun sizeNumber(bytes: Long, unit: SizeUnit): String =
    sizeNumber(bytes, unit, stringResource(Res.string.chat_size_decimal))

private fun sizeNumber(bytes: Long, unit: SizeUnit, decimal: String): String {
    val value = bytes.coerceAtLeast(0).toDouble() / unit.divisor
    if (unit == SizeUnit.B || value >= 10.0) return value.roundToLong().toString()
    val tenths = (value * 10).roundToLong()
    val whole = tenths / 10
    val fraction = tenths % 10
    return if (fraction == 0L) whole.toString() else "$whole$decimal$fraction"
}

private enum class SizeUnit(val divisor: Double, val label: StringResource) {
    B(1.0, Res.string.chat_size_b),
    KB(1_000.0, Res.string.chat_size_kb),
    MB(1_000_000.0, Res.string.chat_size_mb),
    GB(1_000_000_000.0, Res.string.chat_size_gb);

    companion object {
        fun of(bytes: Long): SizeUnit =
            when {
                bytes < 1_000 -> B
                bytes < 999_500 -> KB
                bytes < 999_500_000 -> MB
                else -> GB
            }
    }
}

/** "Today", "Yesterday", "5 December". */
@Composable
internal fun dayLabelText(day: DayLabel): String =
    when (day) {
        DayLabel.Today -> stringResource(Res.string.chat_day_today)
        DayLabel.Yesterday -> stringResource(Res.string.chat_day_yesterday)
        is DayLabel.Date -> {
            // ISO yyyy-MM-dd: the day of month without depending on the kotlinx-datetime property name.
            val dayOfMonth = day.date.toString().takeLast(2).toIntOrNull() ?: 1
            stringResource(Res.string.chat_day_date, dayOfMonth, stringResource(MONTHS[day.date.month.ordinal]))
        }
    }

private val MONTHS =
    listOf(
        Res.string.chat_month_1,
        Res.string.chat_month_2,
        Res.string.chat_month_3,
        Res.string.chat_month_4,
        Res.string.chat_month_5,
        Res.string.chat_month_6,
        Res.string.chat_month_7,
        Res.string.chat_month_8,
        Res.string.chat_month_9,
        Res.string.chat_month_10,
        Res.string.chat_month_11,
        Res.string.chat_month_12,
    )

/** The Unicode name of a quick reaction for screen readers ("thumbs up"); any other emoji is read as itself. */
@Composable
internal fun emojiName(emoji: String): String =
    when (QuickReaction.of(emoji)) {
        QuickReaction.ThumbsUp -> stringResource(Res.string.chat_emoji_thumbs_up)
        QuickReaction.RedHeart -> stringResource(Res.string.chat_emoji_red_heart)
        QuickReaction.Joy -> stringResource(Res.string.chat_emoji_joy)
        QuickReaction.OpenMouth -> stringResource(Res.string.chat_emoji_open_mouth)
        QuickReaction.Cry -> stringResource(Res.string.chat_emoji_cry)
        QuickReaction.FoldedHands -> stringResource(Res.string.chat_emoji_folded_hands)
        null -> emoji
    }

/** One line for a body: the text, the file name, "Photo", "Photo · Water point", "3 photos", "Voice message". */
@Composable
internal fun bodySummary(body: Body): String =
    when (body) {
        is Body.Text -> body.text
        is Body.File ->
            if (body.photo) stringResource(Res.string.chat_kind_photo) else fileText(body.name, body.caption)
        is Body.Photos -> if (body.photos.size > 1) photosText(body) else photoText(body.caption)
        is Body.Voice -> stringResource(Res.string.chat_kind_voice)
        Body.NeedsUpdate -> stringResource(Res.string.chat_body_needs_update)
    }

@Composable
private fun photosText(body: Body.Photos): String {
    val count = pluralStringResource(Res.plurals.chat_photos, body.photos.size, body.photos.size)
    return if (body.caption.isEmpty()) count else stringResource(Res.string.chat_meta_join, count, body.caption)
}

/** The spoken status of an own message ("Delivered"). */
@Composable
internal fun statusText(status: MessageStatus): String =
    stringResource(
        when (status) {
            MessageStatus.Queued -> Res.string.status_queued
            MessageStatus.Sending -> Res.string.status_sending
            MessageStatus.Sent -> Res.string.status_sent
            MessageStatus.Delivered -> Res.string.status_delivered
            MessageStatus.Read -> Res.string.chat_status_read
            MessageStatus.Failed -> Res.string.chat_status_failed
        },
    )

/** "Nearby", "Via 2 hops", "Out of range", "Out of range, seen 14:20". */
@Composable
internal fun reachText(reach: Reach): String =
    when (reach) {
        Reach.Nearby -> stringResource(Res.string.reach_nearby)
        is Reach.ViaHops -> pluralStringResource(Res.plurals.chat_reach_hops, reach.hops, reach.hops)
        is Reach.OutOfRange ->
            reach.lastSeen?.let { stringResource(Res.string.chat_reach_seen, it) }
                ?: stringResource(Res.string.reach_not_nearby)
    }

/** Status icon map: radar, route, link_off. */
internal fun reachIcon(reach: Reach): DrawableResource =
    when (reach) {
        Reach.Nearby -> Res.drawable.ic_radar
        is Reach.ViaHops -> Res.drawable.ic_route
        is Reach.OutOfRange -> Res.drawable.ic_link_off
    }

@Composable
internal fun transportText(transport: Transport): String =
    when (transport) {
        Transport.Bluetooth -> stringResource(Res.string.transport_ble)
        Transport.FastTransfer -> stringResource(Res.string.chat_transport_fast)
    }

/** Status icon map: bluetooth, wifi_tethering. */
internal fun transportIcon(transport: Transport): DrawableResource =
    when (transport) {
        Transport.Bluetooth -> Res.drawable.ic_bluetooth
        Transport.FastTransfer -> Res.drawable.ic_wifi_tethering
    }

/** Joins non-blank parts into sentences ("Sam: Are you there? 14:02. Delivered."): one spoken line. */
internal fun spokenLine(vararg parts: String?): String = buildString {
    for (part in parts) {
        val text = part?.trim().orEmpty()
        if (text.isEmpty()) continue
        if (isNotEmpty()) append(' ')
        append(text)
        if (text.last() !in SENTENCE_ENDS) append('.')
    }
}

private const val SENTENCE_ENDS = ".?!…"
