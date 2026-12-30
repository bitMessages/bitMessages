package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_network_details
import org.jetbrains.compose.resources.stringResource

/**
 * The network chip at the end of the Chats top row: a 20 dp [icon] in [iconTint] and a short [text] in [textColor]
 * (none: the icon alone). 48 dp min, surface-container-highest, or [glass] over a blurred band (N6 top row).
 * [contentDescription] is the whole spoken state ("12 in this area. Bluetooth mesh and fast transfer on."); the click
 * hint is "Open network details".
 */
@Composable
internal fun NetworkChip(
    icon: Painter,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    interactionSource: MutableInteractionSource? = null,
    glass: Boolean = false,
) {
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            modifier
                .sizeIn(minWidth = AppTokens.Size.touchTarget, minHeight = AppTokens.Size.touchTarget)
                .focusRing(focused, CircleShape, colors.primary)
                .then(
                    if (glass) Modifier.glassSurface(CircleShape)
                    else Modifier.clip(CircleShape).background(colors.surfaceContainerHighest),
                )
                .clickable(
                    interactionSource = interactions,
                    indication = ripple(),
                    onClickLabel = stringResource(Res.string.common_network_details),
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { this.contentDescription = contentDescription }
                .padding(horizontal = NetworkChipDefaults.Padding),
        horizontalArrangement = Arrangement.spacedBy(NetworkChipDefaults.Gap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(AppTokens.Size.iconMedium).clearAndSetSemantics {},
        )
        if (text != null) {
            Text(
                text = text,
                style = NetworkChipDefaults.textStyle,
                color = textColor,
                maxLines = 1,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}
