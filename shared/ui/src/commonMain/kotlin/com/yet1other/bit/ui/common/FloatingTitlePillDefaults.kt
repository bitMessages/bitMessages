package com.yet1other.bit.ui.common

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import com.yet1other.bit.resources.AppTokens

/** Pieces of the title pill's status line: 16 dp icons and body-small text, joined by [Separator]. */
internal object FloatingTitlePillDefaults {
    @Composable
    fun StatusIcon(painter: Painter, modifier: Modifier = Modifier) {
        Icon(painter, contentDescription = null, modifier = modifier.size(AppTokens.Size.iconSmall))
    }

    @Composable
    fun StatusText(text: String, modifier: Modifier = Modifier) {
        Text(
            text,
            modifier = modifier,
            style = MaterialTheme.typography.bodySmall,
            maxLines = if (isLargeText) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
    }

    @Composable
    fun Separator() {
        Text("·", style = MaterialTheme.typography.bodySmall)
    }

    /** A 16 dp icon after the name (verified, favourite, muted). */
    @Composable
    fun TitleIcon(painter: Painter, modifier: Modifier = Modifier) {
        Icon(painter, contentDescription = null, modifier = modifier.size(AppTokens.Size.iconSmall))
    }
}
