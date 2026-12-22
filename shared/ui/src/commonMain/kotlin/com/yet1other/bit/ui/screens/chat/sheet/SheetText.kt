package com.yet1other.bit.ui.screens.chat.sheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.chat.ChatComponent.Body
import com.yet1other.bit.feature.chat.DayLabel
import com.yet1other.bit.feature.chat.Moment
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.common.rememberAppMotion
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/*
 * Words and the quoted-message line the chat overlays share (message info, who reacted, forward). The sheets draw
 * their own compact quote instead of the chat bubble.
 */

/** The nickname, else "Peer 7C41". */
@Composable
internal fun sheetPeerName(name: PeerName): String = name.nickname ?: stringResource(Res.string.peer_name, name.code)

/** "800 KB", "1.4 MB", "18 MB": decimal units, one decimal from 1 to 10 MB. */
@Composable
internal fun sheetBytes(bytes: Long): String {
    val b = bytes.coerceAtLeast(0L)
    if (b < 999_500L) return stringResource(Res.string.chatsheet_size_kb, ((b + 500L) / 1_000L).coerceAtLeast(1L).toInt())
    val tenths = (b + 50_000L) / 100_000L
    return if (tenths >= 100L) {
        stringResource(Res.string.chatsheet_size_mb_whole, ((b + 500_000L) / 1_000_000L).toInt())
    } else {
        stringResource(Res.string.chatsheet_size_mb, (tenths / 10L).toInt(), (tenths % 10L).toInt())
    }
}

/** "Today 14:03", "Yesterday 09:12", "12 Nov 18:40". */
@Composable
internal fun sheetMoment(moment: Moment): String = stringResource(Res.string.chatsheet_moment, sheetDay(moment.day), moment.time)

@Composable
private fun sheetDay(day: DayLabel): String = when (day) {
    DayLabel.Today -> stringResource(Res.string.chatsheet_day_today)
    DayLabel.Yesterday -> stringResource(Res.string.chatsheet_day_yesterday)
    is DayLabel.Date -> {
        val months = stringArrayResource(Res.array.chatsheet_months)
        // ISO yyyy-MM-dd, read from the text so it does not depend on the kotlinx-datetime property names.
        val parts = day.date.toString().split('-')
        val month = parts.getOrNull(parts.size - 2)?.toIntOrNull() ?: 1
        val dayOfMonth = parts.lastOrNull()?.toIntOrNull() ?: 1
        stringResource(Res.string.chatsheet_day_date, dayOfMonth, months.getOrElse(month - 1) { "" })
    }
}

/**
 * One line for a quoted body: “the text”, "Photo · 800 KB", "3 photos · 2.4 MB", "trail-map.pdf · 840 KB",
 * "Voice message · 0:42". [albumAsPhoto]: an album reads "Photo" (who reacted). [spoken]: commas instead of the
 * middle dot, for the screen reader.
 */
@Composable
internal fun sheetBodyLine(body: Body, albumAsPhoto: Boolean = false, spoken: Boolean = false): String {
    val withSize = if (spoken) Res.string.chatsheet_body_with_size_a11y else Res.string.chatsheet_body_with_size
    return when (body) {
        is Body.Text -> stringResource(Res.string.chatsheet_quote, body.text.replace('\n', ' '))
        is Body.File -> stringResource(
            withSize,
            if (body.photo) stringResource(Res.string.chatsheet_body_photo) else body.name,
            sheetBytes(body.bytes),
        )
        is Body.Album ->
            if (albumAsPhoto) {
                stringResource(Res.string.chatsheet_body_photo)
            } else {
                stringResource(withSize, pluralStringResource(Res.plurals.chatsheet_body_photos, body.count, body.count), sheetBytes(body.bytes))
            }
        is Body.Voice -> stringResource(withSize, stringResource(Res.string.chatsheet_body_voice), body.duration)
    }
}

/** Button shapes for [height] (56 dp medium by default) with the press morph; no morph under reduce motion. */
@Composable
internal fun sheetButtonShapes(height: Dp = ButtonDefaults.MediumContainerHeight): ButtonShapes {
    val shapes = ButtonDefaults.shapesFor(height)
    return if (rememberAppMotion().reduceMotion) ButtonShapes(shapes.shape, shapes.shape) else shapes
}

/** A photo or an album: the quote shows the image icon instead of chat_bubble. */
internal fun Body.isPhoto(): Boolean = (this is Body.File && photo) || this is Body.Album

/**
 * The quoted message under a sheet's title, body-medium on-surface-variant: a 20 dp chat_bubble or image icon
 * ([showIcon]) and [maxLines] lines. Screen readers get the spoken line.
 */
@Composable
internal fun SheetQuote(
    body: Body,
    modifier: Modifier = Modifier,
    albumAsPhoto: Boolean = false,
    showIcon: Boolean = true,
    maxLines: Int = 1,
    contentPadding: PaddingValues = PaddingValues(start = 24.dp, end = 24.dp, bottom = 8.dp),
) {
    val shown = sheetBodyLine(body, albumAsPhoto)
    val spoken = sheetBodyLine(body, albumAsPhoto, spoken = true)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(contentPadding)
            .clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showIcon) {
            Icon(
                painter = painterResource(if (body.isPhoto() && !albumAsPhoto) Res.drawable.ic_image else Res.drawable.ic_chat_bubble),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(AppTokens.Size.iconMedium),
            )
        }
        Text(
            text = shown,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
