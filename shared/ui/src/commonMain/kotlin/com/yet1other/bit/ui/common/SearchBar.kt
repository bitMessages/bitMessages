package com.yet1other.bit.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_clear_search
import com.yet1other.bit.resources.common_network_details
import com.yet1other.bit.resources.ic_close
import com.yet1other.bit.resources.ic_search
import com.yet1other.bit.resources.search_open
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

internal object AppSearchBarDefaults {
    /** The design's 16 dp side and 8 dp vertical margins; apply on the caller's side. */
    val OuterPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
}

/**
 * The tab screens' search app bar (M3 baseline search bar): 56 dp pill on surface-container-high, search icon, the
 * field, a clear button while there is a query, then [trailing] (usually a [NetworkChip]). Grows with large text.
 * [inSheet]: 48 dp on surface-container-highest, as in the New message sheet. [placeholder] ("Search chats") is the
 * visible and spoken hint.
 */
@Composable
internal fun AppSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: (String) -> Unit = {},
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    textFieldModifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource? = null,
    inSheet: Boolean = false,
) {
    val interactions = interactionSource ?: remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface)
    Row(
        modifier =
            modifier
                .heightIn(min = if (inSheet) AppTokens.Size.touchTarget else AppTokens.Size.searchBar)
                .focusRing(focused, CircleShape, colors.primary)
                .clip(CircleShape)
                .background(if (inSheet) colors.surfaceContainerHighest else colors.surfaceContainerHigh)
                .padding(
                    start = 16.dp,
                    end = 4.dp,
                    top = if (inSheet) 0.dp else 4.dp,
                    bottom = if (inSheet) 0.dp else 4.dp,
                ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_search),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.icon),
        )
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = textFieldModifier.weight(1f).padding(vertical = 12.dp),
            enabled = enabled,
            textStyle = textStyle,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
            interactionSource = interactions,
            cursorBrush = SolidColor(colors.primary),
            decorationBox = { inner ->
                Box {
                    if (query.isEmpty()) {
                        Text(placeholder, style = textStyle.copy(color = colors.onSurfaceVariant), maxLines = 1)
                    }
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            IconButton(onClick = { onQueryChange("") }) {
                Icon(
                    painter = painterResource(Res.drawable.ic_close),
                    contentDescription = stringResource(Res.string.common_clear_search),
                    tint = colors.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
    }
}

internal object NetworkChipDefaults {
    val Padding = 12.dp
    val Gap = 4.dp

    val textStyle: TextStyle
        @Composable get() = MaterialTheme.typography.labelLarge

    /** The whole chip with a text [text] wide. */
    fun width(text: Dp): Dp = Padding * 2 + AppTokens.Size.iconMedium + Gap + text
}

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

/**
 * The closed search on the rail (N4), a 40 dp circle with the search icon (48 dp touch target) at the top right of
 * Chats and People, in the same glass as the tab bar's pill. Tapping it widens it into the field in place.
 * [contentDescription] is "Search chats" or "Search people".
 */
@Composable
internal fun SearchButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = stringResource(Res.string.search_open),
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    Box(
        modifier =
            modifier
                .size(AppTokens.Size.touchTarget)
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier.size(SearchButtonSize)
                    .focusRing(focused, CircleShape, colors.primary)
                    .glassSurface(CircleShape)
                    .indication(interactions, ripple()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(Res.drawable.ic_search),
                contentDescription = contentDescription,
                tint = colors.onSurface,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
        }
    }
}

private val SearchButtonSize = 40.dp
