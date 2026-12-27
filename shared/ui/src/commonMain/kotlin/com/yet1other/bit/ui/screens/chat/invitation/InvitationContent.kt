package com.yet1other.bit.ui.screens.chat.invitation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.invitation.InvitationComponent
import com.yet1other.bit.feature.chat.invitation.InvitationComponent.Model
import com.yet1other.bit.feature.chat.invitation.InvitationComponent.Person
import com.yet1other.bit.feature.chat.invitation.PreviewInvitationComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_close
import com.yet1other.bit.resources.groups_decline
import com.yet1other.bit.resources.groups_invitation_from
import com.yet1other.bit.resources.groups_invitation_gone_body
import com.yet1other.bit.resources.groups_invitation_gone_title
import com.yet1other.bit.resources.groups_invitation_note
import com.yet1other.bit.resources.groups_join
import com.yet1other.bit.resources.groups_member_invited
import com.yet1other.bit.resources.groups_members
import com.yet1other.bit.resources.ic_link_off
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.EmptyState
import com.yet1other.bit.ui.common.NotSavedSnackbar
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.common.VerifiedIcon
import com.yet1other.bit.ui.common.peerNameSpoken
import com.yet1other.bit.ui.screens.groups.GroupAvatar
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * An invitation to a group (ADR-061), in place of its messages: the avatar and name, who invites, what joining means, Join and Decline, then
 * the members, so that the answer stays on top of a long list. Taken back, it says so and only closes. [barPadding]: the bars over it.
 */
@Composable
internal fun InvitationContent(component: InvitationComponent, modifier: Modifier = Modifier, barPadding: PaddingValues = PaddingValues()) {
    val model by component.model.subscribeAsState()
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        if (model.gone) {
            EmptyState(
                title = stringResource(Res.string.groups_invitation_gone_title),
                icon = painterResource(Res.drawable.ic_link_off),
                body = stringResource(Res.string.groups_invitation_gone_body),
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(barPadding),
                action = { Button(onClick = component::onCloseClicked, shapes = ButtonDefaults.shapes()) { Text(stringResource(Res.string.common_close)) } },
            )
        } else {
            // Empty for the moment until the group is read.
            LazyColumn(Modifier.widthIn(max = MaxWidth).fillMaxSize(), contentPadding = barPadding) {
                if (model.name.isNotEmpty()) {
                    item(key = "question", contentType = "question") { Question(model, component::onJoinClicked, component::onDeclineClicked) }
                }
                items(model.others, key = { it.id.value }, contentType = { "member" }) { MemberRow(it) }
            }
        }
        NotSavedSnackbar(component.notSaved, Modifier.align(Alignment.BottomCenter).padding(bottom = barPadding.calculateBottomPadding()))
    }
}

@Composable
private fun Question(model: Model, onJoinClick: () -> Unit, onDeclineClick: () -> Unit) {
    val gap = AppTokens.Spacing.space200
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = gap, vertical = AppTokens.Spacing.space300),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        GroupAvatar(model.name, model.colorIndex, AvatarSize.Hero)
        Text(
            text = model.name,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        model.inviter?.let { Inviter(it) }
        Text(
            text = stringResource(Res.string.groups_invitation_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space100)) {
            FilledTonalButton(onDeclineClick, ButtonDefaults.shapes(), Modifier.weight(1f), enabled = !model.answering) {
                Text(stringResource(Res.string.groups_decline), textAlign = TextAlign.Center)
            }
            Button(onJoinClick, ButtonDefaults.shapes(), Modifier.weight(1f), enabled = !model.answering) {
                Text(stringResource(Res.string.groups_join), textAlign = TextAlign.Center)
            }
        }
        Text(
            text = pluralStringResource(Res.plurals.groups_members, model.members, model.members),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(top = AppTokens.Spacing.space100).semantics { heading() },
        )
    }
}

/** A card with the creator: their name, code and badge matter most here, since anybody can call themselves Sam. */
@Composable
private fun Inviter(person: Person) {
    val line = stringResource(Res.string.groups_invitation_from)
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        PersonLine(person, line, Modifier.padding(AppTokens.Spacing.space200))
    }
}

@Composable
private fun MemberRow(person: Person) = PersonLine(
    person = person,
    line = if (person.joined) null else stringResource(Res.string.groups_member_invited),
    modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .padding(horizontal = AppTokens.Spacing.space200, vertical = AppTokens.Spacing.space100),
)

/** One stop for a screen reader: "Sam, verified, fingerprint starts 7C41. Invites you". */
@Composable
private fun PersonLine(person: Person, line: String?, modifier: Modifier) {
    val label = listOfNotNull(peerNameSpoken(person.name, person.verified), line).joinToString(". ")
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space200),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PeerAvatar(person.avatar, person.name.initial, AvatarSize.Medium)
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space50), verticalAlignment = Alignment.CenterVertically) {
                PeerNameLine(person.name, MaterialTheme.typography.bodyLarge, Modifier.weight(1f, fill = false))
                if (person.verified) VerifiedIcon()
            }
            if (line != null) Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val MaxWidth = 560.dp

@Preview
@Composable
private fun InvitationLightPreview() {
    AppTheme(darkTheme = false) { Surface { InvitationContent(PreviewInvitationComponent()) } }
}

@Preview
@Composable
private fun InvitationGonePreview() {
    AppTheme(darkTheme = true) { Surface { InvitationContent(PreviewInvitationComponent(gone = true)) } }
}
