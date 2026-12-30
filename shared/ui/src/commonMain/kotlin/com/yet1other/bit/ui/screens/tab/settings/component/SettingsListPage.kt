package com.yet1other.bit.ui.screens.tab.settings.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yet1other.bit.ui.common.EmptyState
import com.yet1other.bit.ui.common.GroupedListDefaults
import com.yet1other.bit.ui.common.TextBesideButton

/**
 * A page that is one list of people or chats (Settings7 board): [items] with a [note] under them, [empty] when there
 * are none, and nothing while they are null (not loaded). [footer] stands under both. The one who leaves the list goes
 * with an animation.
 */
@Composable
internal fun <T> SettingsListPage(
    title: String,
    onBack: () -> Unit,
    items: List<T>?,
    key: (T) -> Any,
    note: String,
    empty: String,
    emptyIcon: Painter,
    modifier: Modifier = Modifier,
    snackbars: SnackbarHostState? = null,
    footer: (@Composable () -> Unit)? = null,
    row: @Composable (index: Int, count: Int, item: T) -> Unit,
) {
    Box(modifier) {
        SettingsLazyPage(title, onBack) {
            if (items != null) {
                itemsIndexed(items, key = { _, item -> key(item) }) { index, item ->
                    Box(Modifier.animateItem().padding(bottom = GroupedListDefaults.Gap)) {
                        row(index, items.size, item)
                    }
                }
                item(key = "note", contentType = "note") {
                    if (items.isEmpty()) {
                        EmptyState(title = empty, icon = emptyIcon, modifier = Modifier.fillMaxWidth())
                    } else {
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
                        )
                    }
                }
                if (footer != null) item(key = "footer", contentType = "footer") { footer() }
            }
        }
        if (snackbars != null) {
            SnackbarHost(
                snackbars,
                Modifier.align(Alignment.BottomCenter)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                    ),
            )
        }
    }
}

/** Beside the label of a row's button. */
private val ButtonInset = 12.dp

/** A row of [SettingsListPage] with a button at its end; large text puts the button under the name. */
@Composable
internal fun SettingsPersonRow(
    index: Int,
    count: Int,
    avatar: @Composable () -> Unit,
    action: String,
    actionLabel: String,
    onAction: () -> Unit,
    summary: String? = null,
    name: @Composable () -> Unit,
) {
    PersonRow(Modifier.background(GroupedListDefaults.rowColor, GroupedListDefaults.shape(index, count)), avatar) {
        TextBesideButton(minTextWidth = 112.dp, Modifier.weight(1f), labelInset = ButtonInset) {
            NameAndSummary(name, summary)
            TextButton(
                onClick = onAction,
                shapes = settingsButtonShapes(),
                modifier = Modifier.semantics { contentDescription = actionLabel },
                contentPadding = PaddingValues(horizontal = ButtonInset, vertical = 8.dp),
            ) {
                Text(action)
            }
        }
    }
}

/** A row of [SettingsListPage] that opens something. */
@Composable
internal fun SettingsPersonRow(
    index: Int,
    count: Int,
    avatar: @Composable () -> Unit,
    onClick: () -> Unit,
    onClickLabel: String,
    summary: String? = null,
    name: @Composable () -> Unit,
) {
    PersonRow(
        Modifier.clip(GroupedListDefaults.shape(index, count))
            .background(GroupedListDefaults.rowColor)
            .clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick),
        avatar,
    ) {
        Box(Modifier.weight(1f)) { NameAndSummary(name, summary) }
        SettingsChevron()
    }
}

@Composable
private fun PersonRow(modifier: Modifier, avatar: @Composable () -> Unit, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier =
            modifier.fillMaxWidth().heightIn(min = SettingsRowMinHeight).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        avatar()
        content()
    }
}

@Composable
private fun NameAndSummary(name: @Composable () -> Unit, summary: String?) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        name()
        if (summary != null) {
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
