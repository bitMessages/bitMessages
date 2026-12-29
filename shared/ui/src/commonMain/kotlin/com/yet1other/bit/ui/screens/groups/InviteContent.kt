package com.yet1other.bit.ui.screens.groups

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.group.GroupCandidate
import com.yet1other.bit.feature.groups.invite.InviteComponent
import com.yet1other.bit.feature.groups.invite.PreviewInviteComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_close
import com.yet1other.bit.resources.common_not_saved
import com.yet1other.bit.resources.groups_add
import com.yet1other.bit.resources.groups_add_title
import com.yet1other.bit.resources.groups_add_unavailable
import com.yet1other.bit.resources.groups_create
import com.yet1other.bit.resources.groups_create_unavailable
import com.yet1other.bit.resources.groups_name_help
import com.yet1other.bit.resources.groups_name_label
import com.yet1other.bit.resources.groups_name_left
import com.yet1other.bit.resources.groups_new_title
import com.yet1other.bit.resources.groups_nobody
import com.yet1other.bit.resources.groups_not_possible
import com.yet1other.bit.resources.groups_obstacle_in
import com.yet1other.bit.resources.groups_obstacle_update
import com.yet1other.bit.resources.groups_search
import com.yet1other.bit.resources.groups_selected
import com.yet1other.bit.resources.ic_close
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.resources.people_no_results
import com.yet1other.bit.resources.reach_nearby
import com.yet1other.bit.resources.reach_not_nearby
import com.yet1other.bit.ui.common.AppSearchBar
import com.yet1other.bit.ui.common.AvatarBadge
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.common.VerifiedIcon
import com.yet1other.bit.ui.common.isLargeText
import com.yet1other.bit.ui.common.peerNameSpoken
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * "New group" or "Add members" (ADR-061), a full page: Close, the title and Create or Add; the name of a new group with the characters left
 * from 80 % of its limit on; a search field; "2 of 49 selected" and a check box per person. Who cannot be chosen is grey and says why. The
 * people scroll under the fields, so that a long list leaves them on screen.
 */
@Composable
fun InviteContent(component: InviteComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(component) {
        component.notices.collect { snackbars.showSnackbar(getString(it.text), duration = SnackbarDuration.Short) }
    }
    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        Column(Modifier.fillMaxSize()) {
            val isNew = model.name != null
            PageBar(
                title = stringResource(if (isNew) Res.string.groups_new_title else Res.string.groups_add_title),
                onClose = component::onCloseClicked,
                action = {
                    DoneButton(
                        text = stringResource(if (isNew) Res.string.groups_create else Res.string.groups_add),
                        unavailable = stringResource(if (isNew) Res.string.groups_create_unavailable else Res.string.groups_add_unavailable),
                        enabled = model.canFinish,
                        onClick = component::onDoneClicked,
                    )
                },
            )
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = AppTokens.Spacing.space200)) {
                model.name?.let { name ->
                    item(key = "name", contentType = "name") { NameField(name, component::onNameChanged) }
                }
                if (!model.nobody) {
                    item(key = "search", contentType = "search") {
                        AppSearchBar(
                            query = model.query,
                            onQueryChange = component::onQueryChanged,
                            placeholder = stringResource(Res.string.groups_search),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = AppTokens.Spacing.space200, vertical = AppTokens.Spacing.space100),
                        )
                    }
                    item(key = "selected", contentType = "header") { SelectedLine(model.selected, model.max) }
                }
                if (model.nobody) {
                    item(key = "note", contentType = "note") { Note(stringResource(Res.string.groups_nobody)) }
                } else if (model.people.isEmpty() && model.query.isNotBlank()) {
                    item(key = "note", contentType = "note") { Note(stringResource(Res.string.people_no_results, model.query.trim())) }
                }
                items(model.people, key = { "p-${it.id.value}" }, contentType = { "person" }) { person ->
                    CandidateRow(person, onClick = { component.onPersonClicked(person.id) })
                }
                item(key = "bottom", contentType = "inset") { Box(Modifier.windowInsetsBottomHeight(WindowInsets.safeDrawing)) }
            }
        }
        SnackbarHost(
            snackbars,
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
        )
    }
}

private val InviteComponent.Notice.text: StringResource
    get() = when (this) {
        InviteComponent.Notice.NotSaved -> Res.string.common_not_saved
        InviteComponent.Notice.NotPossible -> Res.string.groups_not_possible
    }

/** While it is off, a screen reader hears why. */
@Composable
private fun DoneButton(text: String, unavailable: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        enabled = enabled,
        modifier = if (enabled) Modifier else Modifier.semantics { contentDescription = unavailable },
    ) {
        Text(text)
    }
}

@Composable
private fun NameField(name: InviteComponent.Name, onChanged: (String) -> Unit) {
    TextField(
        value = name.text,
        onValueChange = onChanged,
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppTokens.Spacing.space200, vertical = AppTokens.Spacing.space100),
        label = { Text(stringResource(Res.string.groups_name_label)) },
        supportingText = {
            Row(horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space200)) {
                Text(stringResource(Res.string.groups_name_help), Modifier.weight(1f))
                name.left?.let { Text(stringResource(Res.string.groups_name_left, it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            }
        },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        singleLine = true,
    )
}

@Composable
private fun SelectedLine(selected: Int, max: Int) {
    Text(
        text = stringResource(Res.string.groups_selected, selected, max),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(horizontal = AppTokens.Spacing.space200, vertical = AppTokens.Spacing.space100)
            .semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(AppTokens.Spacing.space300),
    )
}

/** One stop for a screen reader: "Sam, fingerprint starts 7C41. In the area", with the state of its check box. */
@Composable
private fun CandidateRow(person: InviteComponent.Person, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val line = stringResource(
        when (person.obstacle) {
            GroupCandidate.Obstacle.NeedsUpdate -> Res.string.groups_obstacle_update
            GroupCandidate.Obstacle.AlreadyIn -> Res.string.groups_obstacle_in
            null -> if (person.reachable) Res.string.reach_nearby else Res.string.reach_not_nearby
        },
    )
    val label = "${peerNameSpoken(person.name, person.verified)}. $line"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = person.selected, enabled = person.enabled, role = Role.Checkbox, onValueChange = { onClick() })
            .semantics { contentDescription = label }
            .heightIn(min = AppTokens.Spacing.space800)
            .padding(horizontal = AppTokens.Spacing.space200, vertical = AppTokens.Spacing.space100),
        horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space200),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val dimmed = if (person.obstacle == null) Modifier else Modifier.alpha(AppTokens.Opacity.disabledContent)
        val radar = painterResource(Res.drawable.ic_radar)
        PeerAvatar(
            avatar = person.avatar,
            initial = person.name.initial,
            size = AvatarSize.Medium,
            modifier = dimmed,
            badge = if (person.reachable) ({ AvatarBadge(icon = radar) }) else null,
        )
        Column(Modifier.weight(1f).clearAndSetSemantics { }) {
            Row(
                modifier = dimmed,
                horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space50),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PeerNameLine(person.name, MaterialTheme.typography.bodyLarge, Modifier.weight(1f, fill = false), color = colors.onSurface)
                if (person.verified) VerifiedIcon()
            }
            // The reason stays readable: only the person is greyed.
            Text(line, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (person.obstacle == null) Checkbox(checked = person.selected, onCheckedChange = null, enabled = person.enabled)
    }
}

@Preview
@Composable
private fun NewGroupLightPreview() {
    AppTheme(darkTheme = false) { InviteContent(PreviewInviteComponent()) }
}

@Preview
@Composable
private fun NewGroupDarkPreview() {
    AppTheme(darkTheme = true) { InviteContent(PreviewInviteComponent()) }
}

@Preview
@Composable
private fun AddMembersPreview() {
    AppTheme(darkTheme = false) { InviteContent(PreviewInviteComponent(isNew = false)) }
}

/**
 * The 64 dp bar of a full-screen page: the tonal Close button, the title (a heading) and an optional [action]
 * (New group's Create). Shared by New chat and New group.
 */
@Composable
private fun PageBar(
    title: String,
    onClose: () -> Unit,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AppTokens.Spacing.space800)
            .padding(start = AppTokens.Spacing.space50, end = AppTokens.Spacing.space200),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space50),
    ) {
        CircleIconButton(
            painter = painterResource(Res.drawable.ic_close),
            contentDescription = stringResource(Res.string.common_close),
            onClick = onClose,
            elevated = false,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = if (isLargeText) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        action?.invoke()
    }
}
