package com.yet1other.bit.ui.screens.call.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.ui.common.isLargeText

/**
 * One big [avatar] with its rings, and the [words] under it. On a low window, as of a phone on its side, the words
 * stand beside the avatar, and the rings give way.
 */
@Composable
internal fun CallPortrait(
    words: CallPortraitWords,
    tint: Color,
    motion: HaloMotion,
    /** Read in the drawing phase only. */
    loudness: () -> Float,
    modifier: Modifier = Modifier,
    chip: (@Composable () -> Unit)? = null,
    /** What scrolls with the words, under them. */
    footer: (@Composable () -> Unit)? = null,
    avatar: @Composable (size: Dp) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val scrolls = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
        val isLow = maxHeight < RoomForRings
        if (isLow && !(isLargeText && maxWidth < RoomForLargeWords)) {
            Row(
                scrolls.padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                avatar(AvatarOnLowPage)
                PortraitWords(words, chip, footer, Alignment.Start, Modifier.weight(1f, fill = false))
            }
        } else {
            Column(
                scrolls.fillMaxWidth().padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (isLow) avatar(AvatarOnLowPage) else CallHalo(tint, motion, loudness) { avatar(AvatarOnPage) }
                PortraitWords(words, chip, footer, Alignment.CenterHorizontally)
            }
        }
    }
}

@Composable
private fun PortraitWords(
    words: CallPortraitWords,
    chip: (@Composable () -> Unit)?,
    footer: (@Composable () -> Unit)?,
    alignment: Alignment.Horizontal,
    modifier: Modifier = Modifier,
) {
    val textAlign = if (alignment == Alignment.Start) TextAlign.Start else TextAlign.Center
    Column(modifier, horizontalAlignment = alignment, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(horizontalAlignment = alignment, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                words.name,
                style = MaterialTheme.typography.headlineMedium,
                textAlign = textAlign,
                modifier = Modifier.semantics { heading() },
            )
            words.status?.let { status ->
                Text(
                    status,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = textAlign,
                )
            }
        }
        chip?.invoke()
        words.note?.let { note ->
            Text(
                note,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = textAlign,
                modifier = Modifier.widthIn(max = 300.dp),
            )
        }
        footer?.invoke()
    }
}

private val AvatarOnPage = 136.dp
private val AvatarOnLowPage = 96.dp
private val RoomForRings = 320.dp
private val RoomForLargeWords = 600.dp
