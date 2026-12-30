package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yet1other.bit.feature.chat.MessageStatus
import com.yet1other.bit.feature.chat.main.ChatComponent.Body
import com.yet1other.bit.resources.AppTheme

/**
 * One to three emoji sent alone (Big-emoji.dc.html): no bubble, the emoji at 64, 48 or 40 sp in the system emoji font,
 * which grow with the font size up to twice, and the time with the status on a small chip under them on the sender's
 * side. Each emoji is drawn by itself, so [playback] can play one ([AnimatedEmoji]) and the row can tell which one was
 * tapped; without [playback] all stay still. Hidden from screen readers like every bubble: the row's label reads the
 * emoji and its actions play them.
 */
@Composable
internal fun BigEmoji(
    body: Body.Text,
    mine: Boolean,
    time: String,
    status: MessageStatus?,
    modifier: Modifier = Modifier,
    playback: EmojiPlayback? = null,
    edited: Boolean = false,
) {
    val size = bigEmojiSize(body.bigEmoji.size)
    Column(
        modifier = modifier.padding(vertical = 2.dp),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // Wraps only when a very large font leaves no room for three.
        FlowRow(
            modifier = Modifier.clearAndSetSemantics {},
            horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        ) {
            body.bigEmoji.forEachIndexed { index, emoji ->
                AnimatedEmoji(
                    emoji = emoji,
                    playing = playback?.isPlaying(index) == true,
                    onFinished = { playback?.onFinished(index) },
                    modifier = Modifier.onPlaced { playback?.onPlaced(index, it) },
                ) {
                    Text(text = emoji, fontSize = size, lineHeight = size * 1.15f)
                }
            }
        }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
            BubbleTimeRow(
                time = time,
                status = status,
                edited = edited,
                modifier =
                    Modifier.clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

/** 64, 48 or 40 sp for one, two or three emoji; past a font scale of 2 the size stops growing. */
@Composable
internal fun bigEmojiSize(count: Int): TextUnit {
    val base =
        when (count) {
            1 -> 64f
            2 -> 48f
            else -> 40f
        }
    val scale = LocalDensity.current.fontScale
    return if (scale > MAX_SCALE) (base * MAX_SCALE / scale).sp else base.sp
}

private const val MAX_SCALE = 2f

@Preview
@Composable
private fun BigEmojiPreview() {
    AppTheme {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BigEmoji(Body.Text("👍🏽", listOf("👍🏽")), mine = true, time = "14:05", status = MessageStatus.Read)
                BigEmoji(Body.Text("🔥🔥", listOf("🔥", "🔥")), mine = false, time = "14:06", status = null)
                BigEmoji(
                    Body.Text("🇬🇪😂🎉", listOf("🇬🇪", "😂", "🎉")),
                    mine = true,
                    time = "14:07",
                    status = MessageStatus.Sent,
                )
            }
        }
    }
}
