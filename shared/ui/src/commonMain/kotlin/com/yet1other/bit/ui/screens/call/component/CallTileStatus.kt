package com.yet1other.bit.ui.screens.call.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_mic
import com.yet1other.bit.resources.ic_mic_off
import org.jetbrains.compose.resources.painterResource

/** The line at the bottom of a [CallTile]. [muted] is null while there is nothing to mute. */
@Composable
internal fun CallTileStatus(status: String, muted: Boolean?, modifier: Modifier = Modifier) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space50),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (muted != null) {
            Icon(
                painterResource(if (muted) Res.drawable.ic_mic_off else Res.drawable.ic_mic),
                contentDescription = null,
                modifier = Modifier.size(AppTokens.Size.iconSmall),
            )
        }
        Text(status, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
