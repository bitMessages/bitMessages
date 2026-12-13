package com.yet1other.bit.ui.screens.live.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_arrow_back
import com.yet1other.bit.resources.ic_link_off
import com.yet1other.bit.resources.ic_public
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.resources.live_back
import com.yet1other.bit.resources.live_banner_left
import com.yet1other.bit.resources.live_banner_public
import com.yet1other.bit.resources.live_in_area
import com.yet1other.bit.resources.live_in_area_description
import com.yet1other.bit.resources.live_out_of_range
import com.yet1other.bit.resources.live_pill_description
import com.yet1other.bit.resources.live_title
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.FloatingTitlePill
import com.yet1other.bit.ui.common.FloatingTitlePillDefaults
import com.yet1other.bit.ui.common.FloatingTopBar
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The Live area's floating top bar: Back ("Back to chats") and the title pill (public icon, "Live area",
 * "radar 12 in this area · Public" or "link_off Out of range"), read as a heading, "Live area. 12 in this area,
 * public." The pill opens nothing and there is no menu.
 */
@Composable
internal fun LiveTopBar(inArea: Int, showBack: Boolean, onBackClicked: () -> Unit, modifier: Modifier = Modifier) {
    val left = inArea == 0
    val reach = if (left) {
        stringResource(Res.string.live_out_of_range)
    } else {
        pluralStringResource(Res.plurals.live_in_area, inArea, inArea)
    }
    val reachDescription = if (left) {
        reach
    } else {
        pluralStringResource(Res.plurals.live_in_area_description, inArea, inArea)
    }
    val reachIcon = painterResource(if (left) Res.drawable.ic_link_off else Res.drawable.ic_radar)
    FloatingTopBar(
        modifier = modifier,
        navigationIcon = if (showBack) {
            {
                CircleIconButton(
                    painter = painterResource(Res.drawable.ic_arrow_back),
                    contentDescription = stringResource(Res.string.live_back),
                    onClick = onBackClicked,
                )
            }
        } else {
            null
        },
        title = {
            FloatingTitlePill(
                title = stringResource(Res.string.live_title),
                modifier = Modifier.semantics { heading() },
                contentDescription = stringResource(Res.string.live_pill_description, reachDescription),
                avatar = { PublicAvatar() },
                status = {
                    FloatingTitlePillDefaults.StatusIcon(reachIcon)
                    FloatingTitlePillDefaults.StatusText(reach)
                },
                compactStatus = { FloatingTitlePillDefaults.StatusIcon(reachIcon) },
            )
        },
    )
}

/** The pill's avatar: a 32 dp surface-container-highest circle with the 20 dp public icon. */
@Composable
private fun PublicAvatar() {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.size(32.dp).clip(CircleShape).background(colors.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_public),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.iconMedium),
        )
    }
}

/**
 * The banner under the top bar (filled card): "Public. Not encrypted. Anyone in this area can read this." with
 * the public icon, or, after you left the area, "You are no longer in this area." with link_off, which screen
 * readers hear when it changes.
 */
@Composable
internal fun LiveBanner(left: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Card(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(if (left) Res.drawable.ic_link_off else Res.drawable.ic_public),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
            Text(
                text = stringResource(if (left) Res.string.live_banner_left else Res.string.live_banner_public),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
