package com.yet1other.bit.ui.screens.groups.invitation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.groups.invitation.InvitationComponent
import com.yet1other.bit.feature.groups.invitation.InvitationComponent.Model
import com.yet1other.bit.feature.groups.invitation.InvitationComponent.Person
import com.yet1other.bit.feature.groups.invitation.PreviewInvitationComponent
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_close
import com.yet1other.bit.resources.groups_decline
import com.yet1other.bit.resources.groups_invitation_from
import com.yet1other.bit.resources.groups_invitation_from_unverified
import com.yet1other.bit.resources.groups_invitation_gone_body
import com.yet1other.bit.resources.groups_invitation_gone_title
import com.yet1other.bit.resources.groups_invitation_note
import com.yet1other.bit.resources.groups_invitation_title
import com.yet1other.bit.resources.groups_join
import com.yet1other.bit.resources.groups_members
import com.yet1other.bit.resources.ic_link_off
import com.yet1other.bit.resources.profile_block
import com.yet1other.bit.ui.common.AppSheetSlot
import com.yet1other.bit.ui.common.EmptyState
import com.yet1other.bit.ui.common.NotSavedSnackbar
import com.yet1other.bit.ui.common.isLargeText
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.block.BlockPeerDialog
import com.yet1other.bit.ui.screens.groups.GroupAvatar
import com.yet1other.bit.ui.screens.groups.GroupPersonLine
import com.yet1other.bit.ui.screens.groups.GroupSheetPreview
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * An invitation to a group (Invite7 board): the avatar and name, how many are in it, who asks, what joining means, Join
 * and Decline, and Block small under them. Taken back, it says so and only closes.
 */
@Composable
internal fun InvitationSheet(component: InvitationComponent?, onDismissRequest: () -> Unit) {
    AppSheetSlot(component, onDismissRequest) { InvitationBody(it) }
}

@Composable
private fun ColumnScope.InvitationBody(component: InvitationComponent) {
    val model by component.model.subscribeAsState()
    val title = stringResource(Res.string.groups_invitation_title, model.name)
    Box(Modifier.fillMaxWidth().weight(1f, fill = false).semantics { paneTitle = title }) {
        when {
            model.gone ->
                EmptyState(
                    title = stringResource(Res.string.groups_invitation_gone_title),
                    icon = painterResource(Res.drawable.ic_link_off),
                    body = stringResource(Res.string.groups_invitation_gone_body),
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 32.dp),
                    action = {
                        Button(onClick = component::onCloseClicked, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(Res.string.common_close))
                        }
                    },
                )
            // Empty for the moment until the group is read.
            model.name.isEmpty() -> Box(Modifier.fillMaxWidth().height(LoadingHeight))
            else -> Question(model, component::onJoinClicked, component::onDeclineClicked, component::onBlockClicked)
        }
        NotSavedSnackbar(component.notSaved, Modifier.align(Alignment.BottomCenter))
    }
    component.dialogSlot.subscribeAsState().value.child?.instance?.let { BlockPeerDialog(it) }
}

@Composable
private fun Question(model: Model, onJoinClick: () -> Unit, onDeclineClick: () -> Unit, onBlockClick: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        // The answer stays on the screen with large text.
        Column(
            modifier =
                Modifier.weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            GroupHead(model)
            model.inviter?.let { Inviter(it) }
            Text(
                text = stringResource(Res.string.groups_invitation_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Answer(model.answering, onJoinClick, onDeclineClick)
        val inviter = model.inviter
        if (inviter == null) {
            Spacer(Modifier.height(16.dp))
        } else {
            TextButton(
                onClick = onBlockClick,
                shapes = ButtonDefaults.shapes(),
                enabled = !model.answering,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 24.dp, vertical = 4.dp),
            ) {
                Text(stringResource(Res.string.profile_block, peerNameText(inviter.name)), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun GroupHead(model: Model) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        GroupAvatar(model.name, model.avatar, 80.dp)
        Text(
            text = model.name,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp).semantics { heading() },
        )
        Text(
            text = pluralStringResource(Res.plurals.groups_members, model.members, model.members),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** A card with the creator: their name, code and badge matter most here, since anybody can call themselves Mariam. */
@Composable
private fun Inviter(person: Person) {
    val line =
        stringResource(
            if (person.verified) Res.string.groups_invitation_from else Res.string.groups_invitation_from_unverified,
        )
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        GroupPersonLine(
            person.name,
            person.avatar,
            person.verified,
            line,
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

/** Side by side, or Join over Decline when the text is large. */
@Composable
private fun Answer(answering: Boolean, onJoinClick: () -> Unit, onDeclineClick: () -> Unit) {
    val join =
        @Composable { modifier: Modifier ->
            Button(onJoinClick, ButtonDefaults.shapes(), modifier.heightIn(min = 48.dp), enabled = !answering) {
                Text(stringResource(Res.string.groups_join), textAlign = TextAlign.Center)
            }
        }
    val decline =
        @Composable { modifier: Modifier ->
            FilledTonalButton(
                onDeclineClick,
                ButtonDefaults.shapes(),
                modifier.heightIn(min = 48.dp),
                enabled = !answering,
            ) {
                Text(stringResource(Res.string.groups_decline), textAlign = TextAlign.Center)
            }
        }
    val place = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 24.dp)
    if (isLargeText) {
        Column(place, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            join(Modifier.fillMaxWidth())
            decline(Modifier.fillMaxWidth())
        }
    } else {
        Row(place, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            decline(Modifier.weight(1f))
            join(Modifier.weight(1f))
        }
    }
}

/** About the height of the question, so the sheet does not jump. */
private val LoadingHeight = 400.dp

@Preview
@Composable
private fun InvitationPreview() = GroupSheetPreview { InvitationBody(PreviewInvitationComponent()) }

@Preview
@Composable
private fun InvitationDarkPreview() = GroupSheetPreview(dark = true) { InvitationBody(PreviewInvitationComponent()) }

@Preview
@Composable
private fun InvitationNotVerifiedPreview() = GroupSheetPreview {
    InvitationBody(PreviewInvitationComponent(verified = false))
}

@Preview
@Composable
private fun InvitationGonePreview() = GroupSheetPreview { InvitationBody(PreviewInvitationComponent(gone = true)) }

@Preview(fontScale = 2f)
@Composable
private fun InvitationLargeTextPreview() = GroupSheetPreview { InvitationBody(PreviewInvitationComponent()) }
