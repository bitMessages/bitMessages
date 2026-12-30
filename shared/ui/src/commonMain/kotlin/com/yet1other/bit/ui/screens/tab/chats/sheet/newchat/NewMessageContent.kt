package com.yet1other.bit.ui.screens.tab.chats.sheet.newchat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.feature.groups.person.PersonReach
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Bluetooth
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.NewMessageComponent.Empty
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.PreviewNewMessageComponent
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.action_open_location
import com.yet1other.bit.resources.common_close
import com.yet1other.bit.resources.groups_new_title
import com.yet1other.bit.resources.groups_section_area
import com.yet1other.bit.resources.groups_section_verified
import com.yet1other.bit.resources.home_bt_denied_action
import com.yet1other.bit.resources.home_new_bt_denied
import com.yet1other.bit.resources.home_new_bt_off
import com.yet1other.bit.resources.home_new_group_size
import com.yet1other.bit.resources.home_new_location_off
import com.yet1other.bit.resources.home_new_message
import com.yet1other.bit.resources.home_new_scan
import com.yet1other.bit.resources.home_new_scan_body
import com.yet1other.bit.resources.ic_bluetooth
import com.yet1other.bit.resources.ic_group_add
import com.yet1other.bit.resources.ic_location_off
import com.yet1other.bit.resources.ic_qr_code_scanner
import com.yet1other.bit.ui.common.SheetHead
import com.yet1other.bit.ui.screens.groups.GroupPersonLine
import com.yet1other.bit.ui.screens.groups.GroupSheetPreview
import com.yet1other.bit.ui.screens.groups.PeopleEmpty
import com.yet1other.bit.ui.screens.groups.PeopleSearchField
import com.yet1other.bit.ui.screens.groups.PeopleSection
import com.yet1other.bit.ui.screens.groups.text
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The first step of the sheet (NewChat7 board): New group, Scan QR code, "Verified" and "In this area now". It fills
 * its sheet.
 */
@Composable
internal fun NewMessageContent(component: NewMessageComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val title = stringResource(Res.string.home_new_message)
    Column(modifier.fillMaxSize().semantics { paneTitle = title }) {
        SheetHead(title, stringResource(Res.string.common_close), component::onCloseClicked)
        PeopleSearchField(model.query, component::onQueryChanged)
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (model.hasActions) {
                item(key = "group", contentType = "action") {
                    ActionRow(
                        icon = Res.drawable.ic_group_add,
                        title = stringResource(Res.string.groups_new_title),
                        line = stringResource(Res.string.home_new_group_size, GroupLimits.MAX_MEMBERS),
                        onClick = component::onNewGroupClicked,
                    )
                }
                item(key = "scan", contentType = "action") {
                    ActionRow(
                        icon = Res.drawable.ic_qr_code_scanner,
                        title = stringResource(Res.string.home_new_scan),
                        line = stringResource(Res.string.home_new_scan_body),
                        onClick = component::onScanClicked,
                    )
                }
            }
            people(Res.string.groups_section_verified, model.verified, component::onPersonClicked)
            people(Res.string.groups_section_area, model.inArea, component::onPersonClicked)
            model.bluetooth?.let {
                item(key = "bluetooth", contentType = "note") { BluetoothNote(it, component::onBluetoothClicked) }
            }
            model.empty?.let { item(key = "empty", contentType = "empty") { PeopleEmpty(found = it == Empty.NoOne) } }
        }
    }
}

@Composable
private fun ActionRow(icon: DrawableResource, title: String, line: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).background(colors.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = colors.onSecondaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = line,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

private fun LazyListScope.people(
    title: StringResource,
    people: List<NewMessageComponent.Person>,
    onClick: (ChatId) -> Unit,
) {
    if (people.isEmpty()) return
    item(key = title.key, contentType = "section") { PeopleSection(stringResource(title)) }
    items(people, key = { it.chat.value }, contentType = { "person" }) { person ->
        GroupPersonLine(
            name = person.name,
            avatar = person.avatar,
            verified = person.verified,
            line = person.reach.text(),
            modifier =
                Modifier.animateItem()
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = { onClick(person.chat) })
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            reach = person.reach == PersonReach.Nearby,
        )
    }
}

/**
 * Why nobody nearby is here. The button does what the one on the Bluetooth card of the list does; Bluetooth off has
 * none in both.
 */
@Composable
private fun BluetoothNote(bluetooth: Bluetooth, onClick: () -> Unit) {
    val (text, action) =
        when (bluetooth) {
            Bluetooth.NotAllowed -> Res.string.home_new_bt_denied to Res.string.home_bt_denied_action
            Bluetooth.LocationOff -> Res.string.home_new_location_off to Res.string.action_open_location
            Bluetooth.On,
            Bluetooth.Off -> Res.string.home_new_bt_off to null // The app cannot turn it on.
        }
    Column {
        PeopleSection(stringResource(Res.string.groups_section_area))
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (action != null)
                FilledTonalButton(onClick, ButtonDefaults.shapes()) {
                    val icon =
                        if (bluetooth == Bluetooth.LocationOff) Res.drawable.ic_location_off
                        else Res.drawable.ic_bluetooth
                    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(action), Modifier.padding(start = 8.dp))
                }
        }
    }
}

@Preview
@Composable
private fun NewMessagePreview() = GroupSheetPreview { NewMessageContent(PreviewNewMessageComponent()) }

@Preview
@Composable
private fun NewMessageDarkPreview() = GroupSheetPreview(dark = true) { NewMessageContent(PreviewNewMessageComponent()) }

@Preview
@Composable
private fun NewMessageSearchPreview() = GroupSheetPreview { NewMessageContent(PreviewNewMessageComponent(query = "a")) }

@Preview
@Composable
private fun NewMessageNothingFoundPreview() = GroupSheetPreview {
    NewMessageContent(PreviewNewMessageComponent(query = "Zaza", empty = Empty.NoResults))
}

@Preview
@Composable
private fun NewMessageNobodyPreview() = GroupSheetPreview {
    NewMessageContent(PreviewNewMessageComponent(empty = Empty.NoOne))
}

@Preview
@Composable
private fun NewMessageBluetoothOffPreview() = GroupSheetPreview {
    NewMessageContent(PreviewNewMessageComponent(bluetooth = Bluetooth.Off))
}

@Preview(fontScale = 2f)
@Composable
private fun NewMessageLargeTextPreview() = GroupSheetPreview { NewMessageContent(PreviewNewMessageComponent()) }

@Preview(fontScale = 3f)
@Composable
private fun NewMessageLargestTextPreview() = GroupSheetPreview { NewMessageContent(PreviewNewMessageComponent()) }
