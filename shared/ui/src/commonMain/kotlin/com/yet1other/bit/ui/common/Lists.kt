package com.yet1other.bit.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_collapsed
import com.yet1other.bit.resources.common_expanded
import com.yet1other.bit.resources.ic_expand_less
import com.yet1other.bit.resources.ic_expand_more
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** A section heading over a list or group: title-small, on-surface-variant, a heading for screen readers. */
@Composable
internal fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
    )
}

/** A [SectionHeader] that folds its section; announces "Expanded" / "Collapsed". 48 dp high. */
@Composable
internal fun CollapsibleSectionHeader(
    text: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = stringResource(if (expanded) Res.string.common_expanded else Res.string.common_collapsed)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = AppTokens.Size.touchTarget)
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics(mergeDescendants = true) {
                    heading()
                    stateDescription = state
                }
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Icon(
            painter = painterResource(if (expanded) Res.drawable.ic_expand_less else Res.drawable.ic_expand_more),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.icon).clearAndSetSemantics {},
        )
    }
}

/**
 * Grouped lists (Settings, Android 16 style): rows on surface-bright over a surface-container page, 2 dp apart; the
 * group's outer corners are large-increased (20 dp), inner corners extra-small (4 dp).
 */
internal object GroupedListDefaults {
    val Gap = 2.dp
    val OuterCorner = AppTokens.Corner.largeIncreased
    val InnerCorner = AppTokens.Corner.extraSmall

    /** Margin between groups. */
    val GroupSpacing = 16.dp

    /** The page behind groups. */
    val pageColor: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceContainer

    val rowColor: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceBright

    /** The resting shape of row [index] of [count]. */
    fun shape(index: Int, count: Int): Shape {
        val top = if (index == 0) OuterCorner else InnerCorner
        val bottom = if (index == count - 1) OuterCorner else InnerCorner
        return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    }

    /** M3 Expressive list shapes for row [index] of [count]; pressed and focused rows still morph. */
    @Composable
    fun shapes(index: Int, count: Int): ListItemShapes = ListItemDefaults.shapes(shape = shape(index, count))
}

/**
 * A group of rows: optional [header] ([SectionHeader]), then [content] with 2 dp between rows. Each row is a
 * [GroupedListItem] (or [GroupedSwitchListItem]) told its index and the group's count.
 */
@Composable
internal fun GroupedListSection(
    modifier: Modifier = Modifier,
    header: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.padding(bottom = GroupedListDefaults.GroupSpacing)) {
        if (header != null) SectionHeader(header)
        Column(verticalArrangement = Arrangement.spacedBy(GroupedListDefaults.Gap), content = content)
    }
}

/**
 * One row of a group (M3 Expressive SegmentedListItem). [onClick] null makes a static row. [index] and [count] pick the
 * corners.
 */
@Composable
internal fun GroupedListItem(
    index: Int,
    count: Int,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    headlineContent: @Composable () -> Unit,
) {
    val rowColor = GroupedListDefaults.rowColor
    if (onClick != null) {
        SegmentedListItem(
            onClick = onClick,
            shapes = GroupedListDefaults.shapes(index, count),
            modifier = modifier.fillMaxWidth(),
            enabled = enabled,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            overlineContent = overlineContent,
            supportingContent = supportingContent,
            onLongClick = onLongClick,
            onLongClickLabel = onLongClickLabel,
            colors = ListItemDefaults.segmentedColors(containerColor = rowColor),
            content = headlineContent,
        )
    } else {
        ListItem(
            headlineContent = headlineContent,
            modifier = modifier.fillMaxWidth().clip(GroupedListDefaults.shape(index, count)),
            overlineContent = overlineContent,
            supportingContent = supportingContent,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            colors = ListItemDefaults.colors(containerColor = rowColor),
        )
    }
}

/** A grouped row with a trailing Switch; the whole row toggles (one "switch" node for screen readers). */
@Composable
internal fun GroupedSwitchListItem(
    index: Int,
    count: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    headlineContent: @Composable () -> Unit,
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        shapes = GroupedListDefaults.shapes(index, count),
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                modifier = Modifier.clearAndSetSemantics {},
            )
        },
        supportingContent = supportingContent,
        colors = ListItemDefaults.segmentedColors(containerColor = GroupedListDefaults.rowColor),
        content = headlineContent,
    )
}
