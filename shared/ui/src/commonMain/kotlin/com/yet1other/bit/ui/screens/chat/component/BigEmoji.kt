package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yet1other.bit.feature.chat.ChatComponent.Body
import com.yet1other.bit.feature.chat.MessageStatus
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.ui.screens.chat.emojipack.rememberPackedEmoji

/**
 * One to three emoji sent alone (Big-emoji.dc.html): no bubble, the emoji at 64, 48 or 40 sp, which grow with the
 * font size up to twice, and the time with the status on a small chip under them on the sender's side. A single
 * emoji that has a bundled Noto animation ([AnimatedEmoji]) plays it once; under reduce motion, or without one,
 * it stays still.
 * Hidden from screen readers like every bubble: the row's label reads the emoji.
 */
@Composable
internal fun BigEmoji(body: Body.Text, mine: Boolean, time: String, status: MessageStatus?, modifier: Modifier = Modifier) {
    val size = bigEmojiSize(body.bigEmoji)
    Column(
        modifier = modifier.padding(vertical = 2.dp),
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val text = body.text.trim()
        val still = @Composable { StillEmoji(text, size, mine) }
        val hidden = Modifier.clearAndSetSemantics { }
        if (body.bigEmoji == 1) AnimatedEmoji(text, size, hidden, still) else Box(hidden) { still() }
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
            BubbleTimeRow(
                time = time,
                status = status,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

/**
 * [text] as images from the optional emoji pack when it has them all (Android only, see [rememberPackedEmoji]),
 * otherwise as text in the system emoji font.
 */
@Composable
private fun StillEmoji(text: String, size: TextUnit, mine: Boolean) {
    val images = rememberPackedEmoji(text)
    if (images == null) {
        Text(
            text = text,
            fontSize = size,
            lineHeight = size * 1.15f,
            textAlign = if (mine) TextAlign.End else TextAlign.Start,
        )
        return
    }
    val side = with(LocalDensity.current) { size.toDp() }
    Row(horizontalArrangement = Arrangement.spacedBy(side * 0.1f)) {
        images.forEach { image ->
            Image(
                bitmap = image,
                contentDescription = null,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.padding(vertical = side * 0.075f).size(side),
            )
        }
    }
}

/** 64, 48 or 40 sp for one, two or three emoji; past a font scale of 2 the size stops growing. */
@Composable
internal fun bigEmojiSize(count: Int): TextUnit {
    val base = when (count) {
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
                BigEmoji(Body.Text("👍🏽", bigEmoji = 1), mine = true, time = "14:05", status = MessageStatus.Read)
                BigEmoji(Body.Text("🔥🔥", bigEmoji = 2), mine = false, time = "14:06", status = null)
                BigEmoji(Body.Text("🇬🇪😂🎉", bigEmoji = 3), mine = true, time = "14:07", status = MessageStatus.Sent)
            }
        }
    }
}
