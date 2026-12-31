package com.yet1other.bit.ui.screens.groups.name

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.groups.name.GroupNameComponent
import com.yet1other.bit.feature.groups.name.GroupNameComponent.Hint
import com.yet1other.bit.feature.groups.name.PreviewGroupNameComponent
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_not_saved
import com.yet1other.bit.resources.groups_back_to_people
import com.yet1other.bit.resources.groups_change_avatar
import com.yet1other.bit.resources.groups_change_avatar_label
import com.yet1other.bit.resources.groups_create
import com.yet1other.bit.resources.groups_encryption_new
import com.yet1other.bit.resources.groups_event_people
import com.yet1other.bit.resources.groups_get_invitation
import com.yet1other.bit.resources.groups_name_help
import com.yet1other.bit.resources.groups_name_label
import com.yet1other.bit.resources.groups_name_longest
import com.yet1other.bit.resources.groups_name_missing
import com.yet1other.bit.resources.groups_name_title
import com.yet1other.bit.resources.groups_not_possible
import com.yet1other.bit.resources.ic_chevron_right
import com.yet1other.bit.resources.ic_edit
import com.yet1other.bit.resources.ic_lock
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.SheetHead
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.groups.GroupAvatar
import com.yet1other.bit.ui.screens.groups.GroupSheetPreview
import com.yet1other.bit.ui.screens.groups.SheetFoot
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The name and the avatar of a new group and who gets an invitation (NewChat7 board), over Create group. It fills its
 * sheet.
 */
@Composable
internal fun GroupNameContent(component: GroupNameComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(component) {
        component.notices.collect { snackbars.showSnackbar(getString(it.text), duration = SnackbarDuration.Short) }
    }
    val title = stringResource(Res.string.groups_name_title)
    Box(modifier.fillMaxSize().semantics { paneTitle = title }) {
        Column {
            SheetHead(title, stringResource(Res.string.groups_back_to_people), component::onBackClicked, back = true)
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                GroupAvatarEdit(
                    model.name,
                    model.avatar,
                    component::onAvatarClicked,
                    Modifier.align(Alignment.CenterHorizontally),
                )
                GroupNameField(
                    name = model.name,
                    onNameChange = component::onNameChanged,
                    help =
                        stringResource(
                            when (model.hint) {
                                Hint.Usual -> Res.string.groups_name_help
                                Hint.Missing -> Res.string.groups_name_missing
                                Hint.Longest -> Res.string.groups_name_longest
                            },
                        ),
                    isError = model.hint == Hint.Missing,
                )
                if (model.people.isNotEmpty()) PeopleCard(model.people, component::onBackClicked)
                EncryptionNote()
            }
            SheetFoot(text = null) {
                Button(component::onCreateClicked, ButtonDefaults.shapes(), enabled = model.canCreate) {
                    Text(stringResource(Res.string.groups_create))
                }
            }
        }
        SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp))
    }
}

private val GroupNameComponent.Notice.text: StringResource
    get() =
        when (this) {
            GroupNameComponent.Notice.NotSaved -> Res.string.common_not_saved
            GroupNameComponent.Notice.NotPossible -> Res.string.groups_not_possible
        }

/** The avatar with its pencil, and "Change avatar" under it: both open the picker. A screen reader hears one button. */
@Composable
internal fun GroupAvatarEdit(name: String, avatar: Avatar, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(Res.string.groups_change_avatar_label)
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box {
            Box(
                Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics {
                    contentDescription = label
                },
            ) {
                GroupAvatar(name, avatar, 96.dp)
            }
            Box(
                modifier =
                    Modifier.align(Alignment.BottomEnd)
                        .offset(4.dp, 4.dp)
                        .size(36.dp)
                        .background(colors.surfaceContainerLow, CircleShape)
                        .padding(3.dp)
                        .background(colors.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(Res.drawable.ic_edit),
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        TextButton(onClick, ButtonDefaults.shapes(), Modifier.clearAndSetSemantics {}) {
            Text(stringResource(Res.string.groups_change_avatar))
        }
    }
}

/** It takes no more than fits the limit; [help] says so. */
@Composable
internal fun GroupNameField(
    name: String,
    onNameChange: (String) -> Unit,
    help: String,
    isError: Boolean = false,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = name,
        onValueChange = onNameChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(stringResource(Res.string.groups_name_label)) },
        supportingText = { Text(help, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) },
        isError = isError,
        keyboardOptions =
            KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        singleLine = true,
    )
}

/** Up to three avatars over one another, "3 people get an invitation" and their names; a tap goes back to choose. */
@Composable
private fun PeopleCard(people: List<GroupNameComponent.Person>, onClick: () -> Unit) {
    val names = people.map { peerNameText(it.name) }
    val shown =
        if (people.size > PILE) {
            pluralStringResource(Res.plurals.groups_event_people, people.size - 2, names[0], names[1], people.size - 2)
        } else {
            names.joinToString(", ")
        }
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(AppTokens.Corner.largeIncreased))
                .background(MaterialTheme.colorScheme.surfaceBright)
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
            people.take(PILE).forEach { person ->
                Box(
                    Modifier.size(36.dp).background(MaterialTheme.colorScheme.surfaceBright, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    PeerAvatar(person.avatar, person.name.initial, 32.dp)
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                pluralStringResource(Res.plurals.groups_get_invitation, people.size, people.size),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(shown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            painterResource(Res.drawable.ic_chevron_right),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EncryptionNote() {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(
            painterResource(Res.drawable.ic_lock),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(20.dp),
        )
        Text(
            stringResource(Res.string.groups_encryption_new),
            style = MaterialTheme.typography.bodyMedium,
            color = color,
        )
    }
}

private const val PILE = 3

@Preview
@Composable
private fun NameFilledPreview() = GroupSheetPreview { GroupNameContent(PreviewGroupNameComponent()) }

@Preview
@Composable
private fun NameDarkPreview() = GroupSheetPreview(dark = true) { GroupNameContent(PreviewGroupNameComponent()) }

@Preview
@Composable
private fun NameEmptyPreview() = GroupSheetPreview { GroupNameContent(PreviewGroupNameComponent(name = "")) }

@Preview
@Composable
private fun NameMissingPreview() = GroupSheetPreview {
    GroupNameContent(PreviewGroupNameComponent(name = "", hint = Hint.Missing))
}

@Preview
@Composable
private fun NameLongestPreview() = GroupSheetPreview {
    GroupNameContent(
        PreviewGroupNameComponent(name = "Water, first aid and the night watch of Camp B 2", hint = Hint.Longest),
    )
}

@Preview(fontScale = 2f)
@Composable
private fun NameLargeTextPreview() = GroupSheetPreview { GroupNameContent(PreviewGroupNameComponent()) }
