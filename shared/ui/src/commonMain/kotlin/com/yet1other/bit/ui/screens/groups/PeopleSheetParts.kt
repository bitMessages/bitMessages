package com.yet1other.bit.ui.screens.groups

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.groups_nobody_body
import com.yet1other.bit.resources.groups_nobody_title
import com.yet1other.bit.resources.groups_not_found_body
import com.yet1other.bit.resources.groups_not_found_title
import com.yet1other.bit.resources.groups_search
import com.yet1other.bit.resources.ic_group
import com.yet1other.bit.resources.ic_person_search
import com.yet1other.bit.ui.common.AppSearchBar
import com.yet1other.bit.ui.common.EmptyState
import com.yet1other.bit.ui.common.SheetHandle
import com.yet1other.bit.ui.common.TextBesideButton
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The search field of a sheet with people: it stays while they scroll. */
@Composable
internal fun PeopleSearchField(query: String, onQueryChange: (String) -> Unit) {
    AppSearchBar(
        query = query,
        onQueryChange = onQueryChange,
        placeholder = stringResource(Res.string.groups_search),
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        inSheet = true,
    )
}

/** "Verified", "In this area now". */
@Composable
internal fun PeopleSection(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier =
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics {
                heading()
            },
    )
}

/** Nobody is here yet, or nobody was found. */
@Composable
internal fun PeopleEmpty(found: Boolean) {
    EmptyState(
        title = stringResource(if (found) Res.string.groups_nobody_title else Res.string.groups_not_found_title),
        body = stringResource(if (found) Res.string.groups_nobody_body else Res.string.groups_not_found_body),
        icon = painterResource(if (found) Res.drawable.ic_group else Res.drawable.ic_person_search),
        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
    )
}

/** What a step does next, under its content: [text] with its [button] beside it, or over it when the words are long. */
@Composable
internal fun SheetFoot(text: String?, button: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        TextBesideButton(minTextWidth = 120.dp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box { button() }
        }
    }
}

/** The body of a sheet in a static preview, where a modal sheet does not render: its colour and its size. */
@Composable
internal fun GroupSheetPreview(dark: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    AppTheme(darkTheme = dark) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.size(width = 390.dp, height = 804.dp)) {
                SheetHandle()
                content()
            }
        }
    }
}
