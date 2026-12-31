package com.yet1other.bit.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_search
import com.yet1other.bit.resources.search_open
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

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
