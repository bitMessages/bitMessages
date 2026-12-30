package com.yet1other.bit.ui.screens.tab.settings.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_chevron_right
import com.yet1other.bit.resources.settings_date
import com.yet1other.bit.resources.settings_month_1
import com.yet1other.bit.resources.settings_month_10
import com.yet1other.bit.resources.settings_month_11
import com.yet1other.bit.resources.settings_month_12
import com.yet1other.bit.resources.settings_month_2
import com.yet1other.bit.resources.settings_month_3
import com.yet1other.bit.resources.settings_month_4
import com.yet1other.bit.resources.settings_month_5
import com.yet1other.bit.resources.settings_month_6
import com.yet1other.bit.resources.settings_month_7
import com.yet1other.bit.resources.settings_month_8
import com.yet1other.bit.resources.settings_month_9
import com.yet1other.bit.resources.settings_none
import com.yet1other.bit.ui.common.GroupedListDefaults
import com.yet1other.bit.ui.common.TextBesideButton
import com.yet1other.bit.ui.common.rememberAppMotion
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Settings rows are at least 64 dp high, a title with its summary or without. */
internal val SettingsRowMinHeight = 64.dp

/**
 * M3 Expressive button shapes for a button [height]: the corner morphs on press, except under reduce motion, where only
 * the state layer shows (A11y-motion).
 */
@Composable
internal fun settingsButtonShapes(height: Dp = ButtonDefaults.MinHeight): ButtonShapes {
    val shapes = ButtonDefaults.shapesFor(height)
    return if (rememberAppMotion().reduceMotion) ButtonDefaults.shapes(shapes.shape, shapes.shape) else shapes
}

/** The color of the circle behind a row's icon: what the row is about. */
internal enum class SettingsTone {
    Primary,
    Secondary,
    Tertiary,
    Neutral,
    Error,
}

/** The leading icon of a settings row, 24 dp in a circle of 40. Decorative. */
@Composable
internal fun SettingsRowIcon(painter: Painter, tone: SettingsTone = SettingsTone.Secondary) {
    val colors = MaterialTheme.colorScheme
    val [container, content] =
        when (tone) {
            SettingsTone.Primary -> colors.primaryContainer to colors.onPrimaryContainer
            SettingsTone.Secondary -> colors.secondaryContainer to colors.onSecondaryContainer
            SettingsTone.Tertiary -> colors.tertiaryContainer to colors.onTertiaryContainer
            SettingsTone.Neutral -> colors.surfaceContainerHighest to colors.onSurfaceVariant
            SettingsTone.Error -> colors.errorContainer to colors.onErrorContainer
        }
    Box(Modifier.size(40.dp).background(container, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painter, contentDescription = null, tint = content, modifier = Modifier.size(AppTokens.Size.icon))
    }
}

/**
 * A row that says something and opens nothing; [title] and what is under it start where the text of a [SettingsNavRow]
 * does.
 */
@Composable
internal fun SettingsInfoRow(
    index: Int,
    count: Int,
    icon: Painter,
    modifier: Modifier = Modifier,
    tone: SettingsTone = SettingsTone.Secondary,
    supportingContent: (@Composable () -> Unit)? = null,
    title: @Composable () -> Unit,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(GroupedListDefaults.rowColor, GroupedListDefaults.shape(index, count))
                .heightIn(min = SettingsRowMinHeight)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsRowIcon(icon, tone)
        Column(Modifier.weight(1f).align(Alignment.CenterVertically)) {
            CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyLarge, content = title)
            if (supportingContent != null) {
                CompositionLocalProvider(
                    LocalTextStyle provides MaterialTheme.typography.bodyMedium,
                    LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
                    content = supportingContent,
                )
            }
        }
    }
}

/** Rows that belong together: [title] over them in the primary color, [hint] under them. */
@Composable
internal fun SettingsGroup(
    title: String? = null,
    hint: String? = null,
    modifier: Modifier = Modifier,
    rows: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.primary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).semantics { heading() },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(GroupedListDefaults.Gap), content = rows)
        if (hint != null) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
            )
        }
    }
}

/**
 * Something is wrong here: [title] and [text] on the error color, with [action] under them. A screen reader hears it
 * when it comes.
 */
@Composable
internal fun SettingsWarning(
    icon: Painter,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth().padding(bottom = 16.dp),
        shape = RoundedCornerShape(GroupedListDefaults.OuterCorner),
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(AppTokens.Size.icon))
            Column(Modifier.weight(1f)) {
                Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(text, style = MaterialTheme.typography.bodyMedium)
                }
                if (action != null) Box(Modifier.padding(top = 8.dp)) { action() }
            }
        }
    }
}

/** The trailing chevron of a row that opens a page. Decorative. */
@Composable
internal fun SettingsChevron() {
    Icon(
        painter = painterResource(Res.drawable.ic_chevron_right),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(AppTokens.Size.icon),
    )
}

/**
 * A grouped settings row that can show as selected (the open page beside the list on a wide window). Same shapes and
 * colours as GroupedListItem; selected rows take secondary-container. [value] stands at the end, or under a title that
 * has no room for one line beside it.
 */
@Composable
internal fun SettingsNavRow(
    index: Int,
    count: Int,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    titleColor: Color = Color.Unspecified,
    value: String? = null,
    valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = onClick,
        shapes = GroupedListDefaults.shapes(index, count),
        // Only the open page's row says "selected"; the others say nothing (no "not selected" on every row).
        modifier =
            modifier.fillMaxWidth().then(if (selected) Modifier.semantics { this.selected = true } else Modifier),
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        supportingContent = supportingContent,
        colors =
            if (selected) {
                ListItemDefaults.segmentedColors(
                    containerColor = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer,
                    leadingContentColor = colors.onSecondaryContainer,
                    trailingContentColor = colors.onSecondaryContainer,
                    supportingContentColor = colors.onSecondaryContainer,
                )
            } else {
                ListItemDefaults.segmentedColors(containerColor = GroupedListDefaults.rowColor)
            },
    ) {
        if (value == null) {
            Text(title, color = titleColor)
        } else {
            TextBesideButton(minTextWidth = Dp.Infinity, gapUnder = 0.dp) {
                Text(title, color = titleColor)
                Text(value, style = MaterialTheme.typography.bodyMedium, color = valueColor)
            }
        }
    }
}

/** A row that opens a list, with how many are on it at the end: "2", or "None". */
@Composable
internal fun CountRow(
    index: Int,
    count: Int,
    icon: DrawableResource,
    tone: SettingsTone,
    title: String,
    number: Int?,
    onClick: () -> Unit,
) {
    SettingsNavRow(
        index = index,
        count = count,
        title = title,
        onClick = onClick,
        modifier = Modifier.heightIn(min = SettingsRowMinHeight),
        leadingContent = { SettingsRowIcon(painterResource(icon), tone) },
        value = number?.let { if (it > 0) it.toString() else stringResource(Res.string.settings_none) },
        trailingContent = { SettingsChevron() },
    )
}

/** The button of a [SettingsWarning]. */
@Composable
internal fun WarningButton(text: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        shapes = settingsButtonShapes(),
        colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
    ) {
        Text(text)
    }
}

/** A note under a group: a 20 dp icon and body-small text ([padding] 8/16/16 by default, as under the card). */
@Composable
internal fun SettingsNote(
    icon: Painter,
    text: String,
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(padding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            painter = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.iconMedium),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

/** "12 Nov" for a verified, paired or blocked date. */
@Composable
internal fun settingsDate(date: LocalDate): String {
    // ISO yyyy-MM-dd: reads the day without depending on the kotlinx-datetime property name.
    val day = date.toString().substringAfterLast('-').toIntOrNull() ?: 1
    return stringResource(Res.string.settings_date, day, stringResource(Months[date.month.ordinal]))
}

private val Months =
    listOf(
        Res.string.settings_month_1,
        Res.string.settings_month_2,
        Res.string.settings_month_3,
        Res.string.settings_month_4,
        Res.string.settings_month_5,
        Res.string.settings_month_6,
        Res.string.settings_month_7,
        Res.string.settings_month_8,
        Res.string.settings_month_9,
        Res.string.settings_month_10,
        Res.string.settings_month_11,
        Res.string.settings_month_12,
    )
