package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens

/**
 * A 40 dp circle icon button in a 48 dp touch slot. [elevated] adds the floating shadow (level 2) and the dark-theme
 * border; turn it off for a circle inside another surface. The press shows a state layer; no shape morph, so reduce
 * motion needs nothing extra.
 */
@Composable
internal fun CircleIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: CircleIconButtonStyle = CircleIconButtonStyle.Tonal,
    elevated: Boolean = true,
    onClickLabel: String? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val (container, contentColor) =
        when (style) {
            CircleIconButtonStyle.Tonal -> colors.secondaryContainer to colors.onSecondaryContainer
            CircleIconButtonStyle.Surface -> colors.surfaceContainerHigh to colors.onSurfaceVariant
            CircleIconButtonStyle.Filled -> colors.primary to colors.onPrimary
        }
    val border = if (elevated) FloatingBarDefaults.border() else null
    Box(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    enabled = enabled,
                    onClickLabel = onClickLabel,
                    role = Role.Button,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier.size(AppTokens.Size.floatingControl)
                    .focusRing(focused, CircleShape, colors.primary)
                    .shadow(if (elevated && enabled) FloatingBarDefaults.ShadowElevation else 0.dp, CircleShape)
                    .clip(CircleShape)
                    .background(
                        if (enabled) container else colors.onSurface.copy(alpha = AppTokens.Opacity.disabledContainer),
                    )
                    .then(if (border != null) Modifier.border(border, CircleShape) else Modifier)
                    .indication(interactions, ripple()),
            contentAlignment = Alignment.Center,
        ) {
            val tint = if (enabled) contentColor else colors.onSurface.copy(alpha = AppTokens.Opacity.disabledContent)
            CompositionLocalProvider(LocalContentColor provides tint) { content() }
        }
    }
}

/** [CircleIconButton] with a 24 dp icon. [contentDescription] is the button's label. */
@Composable
internal fun CircleIconButton(
    painter: Painter,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: CircleIconButtonStyle = CircleIconButtonStyle.Tonal,
    elevated: Boolean = true,
    onClickLabel: String? = null,
) {
    CircleIconButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        style = style,
        elevated = elevated,
        onClickLabel = onClickLabel,
    ) {
        Icon(painter, contentDescription, Modifier.size(AppTokens.Size.icon))
    }
}
