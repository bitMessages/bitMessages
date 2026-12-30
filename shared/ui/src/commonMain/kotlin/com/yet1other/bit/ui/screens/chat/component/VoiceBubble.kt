package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.chat.MessageStatus
import com.yet1other.bit.feature.chat.main.ChatComponent.Arrival
import com.yet1other.bit.feature.chat.main.ChatComponent.Body
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.chat_removed
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * A voice message inside its bubble (Voice-recorder phase 7): a 40 dp play circle and the bars, then the duration
 * ("0:05 / 0:12" while playing), the primary dot while an incoming one is not played, the time and the status. [onPlay]
 * makes the circle a button that plays or pauses, its tap taken before the bubble's; screen readers get the same as an
 * action of the message row, so the circle itself stays out of their way.
 */
@Composable
internal fun VoiceBody(
    body: Body.Voice,
    mine: Boolean,
    time: String,
    status: MessageStatus?,
    onPlay: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val playing = body.playing
    val removed = body.arrival is Arrival.Removed
    val accent = if (mine) colors.onPrimaryContainer else colors.primary
    val onAccent = if (mine) colors.primaryContainer else colors.onPrimary
    Row(
        modifier = Modifier.width(BubbleDefaults.VoiceWidth - 24.dp).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier.size(40.dp)
                    .clip(CircleShape)
                    .background(if (removed) accent.copy(alpha = 0.38f) else accent)
                    .then(if (onPlay != null) Modifier.clickable(onClick = onPlay) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(if (playing) Res.drawable.ic_pause_filled else Res.drawable.ic_play_arrow_filled),
                contentDescription = null,
                tint = onAccent,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
        }
        Waveform(
            levels = body.levels,
            color = accent,
            played = body.progress,
            modifier = Modifier.weight(1f).height(24.dp),
        )
    }
    Row(
        modifier = Modifier.width(BubbleDefaults.VoiceWidth - 24.dp).padding(start = 48.dp).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val duration =
            body.position?.let { stringResource(Res.string.chat_voice_position, it, body.duration) } ?: body.duration
        Text(duration, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), maxLines = 1)
        val arrival = body.arrival?.takeUnless { removed }?.let { arrivalText(it) }
        if (arrival != null) {
            Text(
                arrival,
                style = MaterialTheme.typography.labelSmall,
                color = if (body.arrival is Arrival.NotReceived) colors.error else LocalContentColor.current,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        } else if (!mine && !body.played && !removed) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(colors.primary))
        }
        Spacer(Modifier.weight(1f))
        BubbleTimeRow(time, status, iconSize = AppTokens.Size.iconSmall)
    }
    // This one stays, so it is read whole: beside the duration and the time there is no room for it.
    if (removed) {
        Text(
            stringResource(Res.string.chat_removed),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.width(BubbleDefaults.VoiceWidth - 24.dp).padding(start = 48.dp).clearAndSetSemantics {},
        )
    }
}

/** "3 of 12 received", "Not received", "Removed from this phone". */
@Composable
internal fun arrivalText(arrival: Arrival): String =
    when (arrival) {
        is Arrival.Partly -> stringResource(Res.string.chat_voice_received_parts, arrival.here, arrival.of)
        Arrival.NotReceived -> stringResource(Res.string.chat_voice_not_received)
        Arrival.NoSpace -> stringResource(Res.string.chat_no_space)
        Arrival.Removed -> stringResource(Res.string.chat_removed)
    }

/**
 * Voice bars: 3 dp wide, 2 dp apart, 4 to 24 dp tall from [levels] (0..1), centred on the height. With [played] (0..1)
 * the bars up to it are full [color] and the rest 40 %; null: all full. [alignEnd] keeps the newest bars at the end
 * (the live recorder) and drops the oldest that do not fit; [fadeStart] fades the first bars out. Decorative.
 */
@Composable
internal fun Waveform(
    levels: List<Float>,
    color: Color,
    modifier: Modifier = Modifier,
    played: Float? = null,
    alignEnd: Boolean = false,
    fadeStart: Boolean = false,
) {
    val unplayed = color.copy(alpha = color.alpha * 0.4f)
    Canvas(modifier.fillMaxWidth()) {
        val bar = 3.dp.toPx()
        val gap = 2.dp.toPx()
        val minHeight = 4.dp.toPx()
        val maxHeight = minOf(24.dp.toPx(), size.height)
        val fit = ((size.width + gap) / (bar + gap)).toInt().coerceAtLeast(0)
        if (fit == 0 || levels.isEmpty()) return@Canvas
        val shown: List<Float> =
            when {
                alignEnd -> levels.takeLast(fit)
                levels.size <= fit -> levels
                else -> List(fit) { i -> levels[(i.toLong() * levels.size / fit).toInt()] }
            }
        val total = shown.size * bar + (shown.size - 1).coerceAtLeast(0) * gap
        val startX = if (alignEnd) size.width - total else 0f
        val playedBars = played?.let { (it.coerceIn(0f, 1f) * shown.size).toInt() }
        val rtl = layoutDirection == LayoutDirection.Rtl
        val fadeBars = 8
        shown.forEachIndexed { index, level ->
            val height = minHeight + (maxHeight - minHeight) * level.coerceIn(0f, 1f)
            val x = startX + index * (bar + gap)
            val left = if (rtl) size.width - x - bar else x
            val base = if (playedBars == null || index < playedBars) color else unplayed
            val alpha =
                if (fadeStart && index < fadeBars && shown.size > fadeBars) (index + 1f) / (fadeBars + 1f) else 1f
            drawRoundRect(
                color = base.copy(alpha = base.alpha * alpha),
                topLeft = Offset(left, (size.height - height) / 2f),
                size = Size(bar, height),
                cornerRadius = CornerRadius(bar / 2f, bar / 2f),
            )
        }
    }
}
