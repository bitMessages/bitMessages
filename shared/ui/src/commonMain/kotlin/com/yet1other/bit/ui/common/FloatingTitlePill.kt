package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens

/**
 * The title pill: 40 dp high (grows with large text), 48 dp touch target, surface-container-high, level 2. It fills the
 * width it gets (in [FloatingTopBar]: what the circles leave). [avatar] is a 32 dp IdentityAvatar. [titleIcons] are 16
 * dp icons after the name (verified, favourite, muted). [titleContent] draws the title itself (a name with its code),
 * in the style it is given. [status] is the status line ([FloatingTitlePillDefaults] has its pieces); large text takes
 * a second row there, and the pill grows.
 *
 * Screen readers get one node: [contentDescription] (the whole spoken line, default [title]) with [onClickLabel].
 * Without [onClick] the pill is static (e.g. "3 selected").
 */
@Composable
internal fun FloatingTitlePill(
    title: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    contentDescription: String? = null,
    avatar: (@Composable () -> Unit)? = null,
    titleIcons: (@Composable RowScope.() -> Unit)? = null,
    titleContent: (@Composable RowScope.(TextStyle) -> Unit)? = null,
    status: (@Composable RowScope.() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
) {
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val border = FloatingBarDefaults.border()
    val label = contentDescription ?: title
    Box(
        modifier =
            modifier
                .padding(horizontal = 4.dp)
                .heightIn(min = AppTokens.Size.touchTarget)
                .then(
                    if (onClick != null) {
                        Modifier.clickable(
                            interactionSource = interactions,
                            indication = null,
                            onClickLabel = onClickLabel,
                            role = Role.Button,
                            onClick = onClick,
                        )
                    } else {
                        Modifier
                    },
                )
                .semantics(mergeDescendants = true) { this.contentDescription = label },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .focusRing(focused, CircleShape, colors.primary)
                    .shadow(FloatingBarDefaults.ShadowElevation, CircleShape)
                    .clip(CircleShape)
                    .background(FloatingBarDefaults.containerColor)
                    .then(if (border != null) Modifier.border(border, CircleShape) else Modifier)
                    .then(if (onClick != null) Modifier.indication(interactions, ripple()) else Modifier)
                    .heightIn(min = AppTokens.Size.floatingControl)
                    .padding(start = if (avatar != null) 4.dp else 12.dp, end = 12.dp, top = 2.dp, bottom = 2.dp)
                    .clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
                avatar?.invoke()
                Column(Modifier.weight(1f)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val style =
                            if (status == null) MaterialTheme.typography.titleMedium
                            else MaterialTheme.typography.titleSmall
                        if (titleContent != null) {
                            titleContent(style)
                        } else {
                            Text(
                                text = title,
                                style = style,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (titleIcons != null) {
                            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                                titleIcons()
                            }
                        }
                    }
                    if (status != null) {
                        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { status() }
                        }
                    }
                }
            }
        }
    }
}
