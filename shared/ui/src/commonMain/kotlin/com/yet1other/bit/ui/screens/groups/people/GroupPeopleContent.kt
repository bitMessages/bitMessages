package com.yet1other.bit.ui.screens.groups.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent
import com.yet1other.bit.feature.groups.people.PreviewGroupPeopleComponent
import com.yet1other.bit.feature.groups.person.PersonReach
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_close
import com.yet1other.bit.resources.common_not_saved
import com.yet1other.bit.resources.groups_add_title
import com.yet1other.bit.resources.groups_back_to_message
import com.yet1other.bit.resources.groups_choose_somebody
import com.yet1other.bit.resources.groups_chosen_people
import com.yet1other.bit.resources.groups_count
import com.yet1other.bit.resources.groups_everybody
import com.yet1other.bit.resources.groups_new_title
import com.yet1other.bit.resources.groups_next
import com.yet1other.bit.resources.groups_not_possible
import com.yet1other.bit.resources.groups_obstacle_update
import com.yet1other.bit.resources.groups_remove_chip
import com.yet1other.bit.resources.groups_section_area
import com.yet1other.bit.resources.groups_section_verified
import com.yet1other.bit.resources.groups_send_invitations
import com.yet1other.bit.resources.groups_they_get_invitation
import com.yet1other.bit.resources.ic_close
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.SheetHead
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.groups.GroupPersonLine
import com.yet1other.bit.ui.screens.groups.GroupSheetPreview
import com.yet1other.bit.ui.screens.groups.PeopleEmpty
import com.yet1other.bit.ui.screens.groups.PeopleSearchField
import com.yet1other.bit.ui.screens.groups.PeopleSection
import com.yet1other.bit.ui.screens.groups.SheetFoot
import com.yet1other.bit.ui.screens.groups.text
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * People for a group (NewChat7 board): the search, a chip for everybody chosen, "Verified" and "In this area now" with
 * a check box each, and Next or "Send invitations". Somebody with an older app is grey and says why. It fills its
 * sheet.
 */
@Composable
internal fun GroupPeopleContent(component: GroupPeopleComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(component) {
        component.notices.collect { snackbars.showSnackbar(getString(it.text), duration = SnackbarDuration.Short) }
    }
    val title = stringResource(if (model.isNew) Res.string.groups_new_title else Res.string.groups_add_title)
    Box(modifier.fillMaxSize().semantics { paneTitle = title }) {
        Column {
            SheetHead(
                title = title,
                buttonLabel =
                    stringResource(if (model.isNew) Res.string.groups_back_to_message else Res.string.common_close),
                onButtonClick = component::onCloseClicked,
                back = model.isNew,
                end = { Count(model) },
            )
            if (!model.nobody) PeopleSearchField(model.query, component::onQueryChanged)
            if (model.chosen.isNotEmpty()) Chips(model.chosen, component::onPersonClicked)
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (model.full) item(key = "full", contentType = "note") { FullNote() }
                people(Res.string.groups_section_verified, model.verified, component::onPersonClicked)
                people(Res.string.groups_section_area, model.inArea, component::onPersonClicked)
                if (model.nobody || (model.query.isNotBlank() && model.verified.isEmpty() && model.inArea.isEmpty())) {
                    item(key = "empty", contentType = "empty") { PeopleEmpty(found = model.nobody) }
                }
            }
            SheetFoot(
                text =
                    when {
                        model.chosen.isEmpty() -> stringResource(Res.string.groups_choose_somebody)
                        model.isNew -> null
                        else -> stringResource(Res.string.groups_they_get_invitation)
                    },
            ) {
                Button(component::onDoneClicked, ButtonDefaults.shapes(), enabled = model.canFinish) {
                    Text(
                        if (model.isNew) stringResource(Res.string.groups_next)
                        else pluralStringResource(Res.plurals.groups_send_invitations, model.chosen.size),
                    )
                }
            }
        }
        SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp))
    }
}

private val GroupPeopleComponent.Notice.text: StringResource
    get() =
        when (this) {
            GroupPeopleComponent.Notice.NotSaved -> Res.string.common_not_saved
            GroupPeopleComponent.Notice.NotPossible -> Res.string.groups_not_possible
        }

/** "3 of 49". */
@Composable
private fun Count(model: GroupPeopleComponent.Model) {
    if (model.max == 0) return
    Text(
        text = stringResource(Res.string.groups_count, model.chosen.size, model.max),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(end = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun FullNote() {
    Text(
        text = stringResource(Res.string.groups_everybody, GroupLimits.MAX_MEMBERS),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp).semantics {
                liveRegion = LiveRegionMode.Polite
            },
    )
}

/** One row that scrolls sideways and shows whoever was chosen last. A tap takes them off. */
@Composable
private fun Chips(chosen: List<GroupPeopleComponent.Chosen>, onClick: (PeerId) -> Unit) {
    val state = rememberLazyListState()
    val last = chosen.last().id
    LaunchedEffect(last) { state.scrollToItem(chosen.lastIndex) }
    val label = stringResource(Res.string.groups_chosen_people)
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(chosen, key = { it.id.value }) { person ->
            val name = peerNameText(person.name)
            val remove = stringResource(Res.string.groups_remove_chip, name)
            InputChip(
                selected = true,
                onClick = { onClick(person.id) },
                label = {
                    Text(
                        name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 160.dp),
                    )
                },
                modifier =
                    Modifier.animateItem().clearAndSetSemantics {
                        contentDescription = remove
                        role = Role.Button
                        onClick {
                            onClick(person.id)
                            true
                        }
                    },
                avatar = { PeerAvatar(person.avatar, person.name.initial, 24.dp) },
                trailingIcon = {
                    Icon(
                        painterResource(Res.drawable.ic_close),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }
    }
}

private fun LazyListScope.people(
    title: StringResource,
    people: List<GroupPeopleComponent.Person>,
    onClick: (PeerId) -> Unit,
) {
    if (people.isEmpty()) return
    item(key = title.key, contentType = "section") { PeopleSection(stringResource(title)) }
    items(people, key = { it.id.value }, contentType = { "person" }) { person ->
        ChoiceRow(person, onClick = { onClick(person.id) }, Modifier.animateItem())
    }
}

/** One stop for a screen reader: "Sam, verified, fingerprint starts 7C41. Nearby", with the state of its check box. */
@Composable
private fun ChoiceRow(person: GroupPeopleComponent.Person, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val line = if (person.needsUpdate) stringResource(Res.string.groups_obstacle_update) else person.reach.text()
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .toggleable(
                    value = person.chosen,
                    enabled = person.enabled,
                    role = Role.Checkbox,
                    onValueChange = { onClick() },
                )
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GroupPersonLine(
            name = person.name,
            avatar = person.avatar,
            verified = person.verified,
            line = line,
            modifier =
                Modifier.weight(1f)
                    .then(if (person.enabled) Modifier else Modifier.alpha(AppTokens.Opacity.disabledContent)),
            reach = person.reach == PersonReach.Nearby,
        )
        Checkbox(checked = person.chosen, onCheckedChange = null, enabled = person.enabled)
    }
}

@Preview
@Composable
private fun PeopleNobodyChosenPreview() = GroupSheetPreview { GroupPeopleContent(PreviewGroupPeopleComponent()) }

@Preview
@Composable
private fun PeopleChosenPreview() = GroupSheetPreview { GroupPeopleContent(PreviewGroupPeopleComponent(chosen = 3)) }

@Preview
@Composable
private fun PeopleChosenDarkPreview() =
    GroupSheetPreview(dark = true) { GroupPeopleContent(PreviewGroupPeopleComponent(chosen = 3)) }

@Preview
@Composable
private fun PeopleEverybodyPreview() = GroupSheetPreview {
    GroupPeopleContent(PreviewGroupPeopleComponent(chosen = 4, max = 4))
}

@Preview
@Composable
private fun PeopleNobodyPreview() = GroupSheetPreview { GroupPeopleContent(PreviewGroupPeopleComponent(nobody = true)) }

@Preview
@Composable
private fun PeopleAddPreview() = GroupSheetPreview {
    GroupPeopleContent(PreviewGroupPeopleComponent(isNew = false, chosen = 1))
}

@Preview(fontScale = 2f)
@Composable
private fun PeopleLargeTextPreview() = GroupSheetPreview { GroupPeopleContent(PreviewGroupPeopleComponent(chosen = 3)) }
