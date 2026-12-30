package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens

internal object EmptyStateDefaults {
    /** The expressive shape behind the icon. Pass null to EmptyState for the bare 32 dp icon. */
    val IconShape: Shape
        @Composable get() = MaterialShapes.Cookie9Sided.toShape()

    /** Container size of the shaped icon. */
    val IconContainerSize = 72.dp

    /** Even above and below: what centres an empty state must not be moved by it. */
    val ContentPadding = PaddingValues(horizontal = 48.dp, vertical = 16.dp)

    /** The usual action: an outlined small button with an optional leading icon. */
    @Composable
    fun ActionButton(text: String, onClick: () -> Unit, icon: Painter? = null) {
        OutlinedButton(onClick = onClick, contentPadding = ButtonDefaults.SmallContentPadding) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.SmallIconSize))
                Text(text, modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
            } else {
                Text(text)
            }
        }
    }
}

/**
 * An empty screen or list: [icon] in an expressive [iconShape] (secondary container), [title] (title-medium, a heading
 * for screen readers), [body] (body-medium, on-surface-variant) and an optional [action] (see
 * [EmptyStateDefaults.ActionButton]). In a list it stands in an [EmptyPage].
 */
@Composable
internal fun EmptyState(
    title: String,
    modifier: Modifier = Modifier,
    icon: Painter? = null,
    body: String? = null,
    iconShape: Shape? = EmptyStateDefaults.IconShape,
    contentPadding: PaddingValues = EmptyStateDefaults.ContentPadding,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        if (icon != null) {
            if (iconShape != null) {
                Box(
                    modifier =
                        Modifier.padding(bottom = 8.dp)
                            .size(EmptyStateDefaults.IconContainerSize)
                            .clip(iconShape)
                            .background(colors.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = icon,
                        contentDescription = null,
                        tint = colors.onSecondaryContainer,
                        modifier = Modifier.size(AppTokens.Size.iconLarge),
                    )
                }
            } else {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(AppTokens.Size.iconLarge),
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        if (body != null) {
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (action != null) {
            Box(Modifier.padding(top = 8.dp)) { action() }
        }
    }
}
