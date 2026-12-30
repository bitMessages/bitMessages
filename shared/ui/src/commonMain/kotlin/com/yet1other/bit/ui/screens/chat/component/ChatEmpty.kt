package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_greeting
import com.yet1other.bit.ui.common.EmptyState
import com.yet1other.bit.ui.common.rememberReduceTransparency
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * An empty chat: a card in the middle of [modifier] with "No messages yet" and who can read what is written here
 * ([emptyWords]). The chat's background shows through it a little. With a [greeting] it has the waving hand in place of
 * the icon, which one tap sends.
 */
@Composable
internal fun ChatEmpty(
    words: EmptyWords,
    greeting: String?,
    onGreetingClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.padding(AppTokens.Spacing.space200).widthIn(max = CardMaxWidth),
            shape = MaterialTheme.shapes.extraLarge,
            color = emptyCardColor(MaterialTheme.colorScheme, solid = rememberReduceTransparency()),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            EmptyState(
                title = words.title,
                icon = if (greeting == null) painterResource(words.icon) else null,
                body = words.body,
                contentPadding = PaddingValues(AppTokens.Spacing.space300),
                action = greeting?.let { { Greeting(it, onGreetingClick) } },
            )
        }
    }
}

/** The hand waves once when the chat opens (Noto) and stands still with reduce motion. */
@Composable
private fun Greeting(emoji: String, onClick: () -> Unit) {
    val label = stringResource(Res.string.chat_greeting)
    val playback = rememberEmojiPlayback(remember(emoji) { listOf(emoji) })
    val size = bigEmojiSize(1)
    Box(
        modifier =
            Modifier.clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label }
                .padding(AppTokens.Spacing.space150),
    ) {
        AnimatedEmoji(
            emoji = emoji,
            playing = playback?.isPlaying(0) == true,
            onFinished = { playback?.onFinished(0) },
            modifier = Modifier.clearAndSetSemantics {},
        ) {
            Text(text = emoji, fontSize = size, lineHeight = size * 1.15f)
        }
    }
}

/** Light enough to see the background, and dense enough to read the text over any of them. */
internal fun emptyCardColor(scheme: ColorScheme, solid: Boolean): Color =
    scheme.surfaceContainerHigh.copy(alpha = if (solid) 1f else CardAlpha)

private const val CardAlpha = 0.88f
private val CardMaxWidth = 320.dp
