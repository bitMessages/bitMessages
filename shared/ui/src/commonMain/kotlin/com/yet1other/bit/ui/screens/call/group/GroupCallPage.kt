package com.yet1other.bit.ui.screens.call.group

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.domain.call.group.GroupCall
import com.yet1other.bit.domain.call.group.GroupCallOutcome
import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.feature.call.group.GroupCallComponent
import com.yet1other.bit.feature.call.group.GroupCallComponent.Model
import com.yet1other.bit.feature.call.group.PreviewGroupCallComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_chip_weak
import com.yet1other.bit.resources.call_close
import com.yet1other.bit.resources.call_end
import com.yet1other.bit.resources.call_group_count
import com.yet1other.bit.resources.call_group_end_label
import com.yet1other.bit.resources.call_group_leave
import com.yet1other.bit.resources.call_group_leave_label
import com.yet1other.bit.resources.call_group_runs_here
import com.yet1other.bit.resources.call_group_runs_on
import com.yet1other.bit.resources.ic_call_end_filled
import com.yet1other.bit.resources.ic_call_filled
import com.yet1other.bit.resources.ic_smartphone
import com.yet1other.bit.resources.ic_warning
import com.yet1other.bit.ui.common.callClock
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.call.component.CallButton
import com.yet1other.bit.ui.screens.call.component.CallButtonKind
import com.yet1other.bit.ui.screens.call.component.CallChip
import com.yet1other.bit.ui.screens.call.component.CallDock
import com.yet1other.bit.ui.screens.call.component.CallDockDefaults
import com.yet1other.bit.ui.screens.call.component.CallPageFrame
import com.yet1other.bit.ui.screens.call.component.CallPortrait
import com.yet1other.bit.ui.screens.call.component.CallPortraitWords
import com.yet1other.bit.ui.screens.call.component.HaloMotion
import com.yet1other.bit.ui.screens.call.component.MicrophoneButton
import com.yet1other.bit.ui.screens.call.component.SpeakerButton
import com.yet1other.bit.ui.screens.call.component.callControlColor
import com.yet1other.bit.ui.screens.groups.GroupAvatar
import com.yet1other.bit.ui.screens.tab.settings.component.settingsButtonShapes
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The page of a call of a group: a tile for everybody in it, or the group while it has nobody to show. */
@Composable
internal fun GroupCallPage(component: GroupCallComponent, model: Model, modifier: Modifier = Modifier) {
    val call = model.call ?: return
    val talking = call.stage as? GroupCallStage.Talking
    val over = call.stage as? GroupCallStage.Over
    val tint = MaterialTheme.colorScheme.primaryContainer
    val showsPeople = talking != null && model.people.isNotEmpty()
    CallPageFrame(
        tint = tint,
        hasTopButtons = over == null,
        onMinimize = component::onMinimizeClicked,
        onChat = component::onChatClicked,
        announcement = groupCallAnnouncement(model, call.stage),
        modifier = modifier,
        title = { if (showsPeople) TitlePill(model) },
    ) {
        if (showsPeople) {
            GroupCallTiles(
                model.people,
                component.speaking,
                muted = call.muted,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp),
            )
            WhoConnects(model, weak = talking.weak, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
        } else {
            CallPortrait(
                CallPortraitWords(
                    model.name,
                    groupCallStatus(model, call.stage),
                    over?.let { groupCallNote(model, it.outcome) },
                ),
                tint = tint,
                motion = if (call.stage == GroupCallStage.Joining) HaloMotion.Ringing else HaloMotion.Still,
                loudness = { 0f },
                modifier = Modifier.weight(1f),
            ) { size ->
                GroupAvatar(model.name, model.avatar, size)
            }
        }
        val bottom = Modifier.widthIn(max = CallDockDefaults.MaxWidth)
        if (over == null) Controls(component, call, bottom) else AfterCall(component, over.outcome, bottom)
    }
}

/** "Hike on Saturday", and under it "4 of 6 · 2:14". */
@Composable
private fun TitlePill(model: Model) {
    Surface(shape = RoundedCornerShape(24.dp), color = callControlColor()) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                model.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(
                    Res.string.call_group_count,
                    model.people.size,
                    CallLimits.GROUP_PEOPLE,
                    callClock(model.seconds),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Everybody hears everybody through one phone, so all know whom to stay near. */
@Composable
private fun WhoConnects(model: Model, weak: Boolean, modifier: Modifier = Modifier) {
    if (weak) {
        CallChip(Res.drawable.ic_warning, stringResource(Res.string.call_chip_weak), modifier, bad = true)
    } else {
        CallChip(
            Res.drawable.ic_smartphone,
            model.host?.let { stringResource(Res.string.call_group_runs_on, peerNameText(it)) }
                ?: stringResource(Res.string.call_group_runs_here),
            modifier,
        )
    }
}

@Composable
private fun Controls(component: GroupCallComponent, call: GroupCall, modifier: Modifier = Modifier) {
    val isHost = call.host == null
    CallDock(modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        SpeakerButton(call.speaker, component::onSpeakerClicked)
        MicrophoneButton(call.muted, component::onMuteClicked)
        CallButton(
            Res.drawable.ic_call_end_filled,
            stringResource(if (isHost) Res.string.call_end else Res.string.call_group_leave),
            CallButtonKind.End,
            component::onLeaveClicked,
            description =
                stringResource(if (isHost) Res.string.call_group_end_label else Res.string.call_group_leave_label),
        )
    }
}

@Composable
private fun AfterCall(component: GroupCallComponent, outcome: GroupCallOutcome, modifier: Modifier = Modifier) {
    val again = outcome.again ?: return
    Column(
        modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Button(component::onAgainClicked, settingsButtonShapes(), Modifier.fillMaxWidth()) {
            Icon(painterResource(Res.drawable.ic_call_filled), contentDescription = null, Modifier.size(20.dp))
            Text(stringResource(again), Modifier.padding(start = 8.dp))
        }
        TextButton(component::onCloseClicked, settingsButtonShapes(), Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.call_close))
        }
    }
}

@Composable
private fun PagePreview(model: Model, darkTheme: Boolean = false, speaking: Set<Int> = emptySet()) {
    AppTheme(darkTheme = darkTheme) { GroupCallPage(PreviewGroupCallComponent(model, speaking), model) }
}

@Preview
@Composable
private fun GroupCallLightPreview() {
    PagePreview(previewGroupCallModel(GroupCallStage.Talking(sinceMs = 0)), speaking = setOf(1))
}

@Preview
@Composable
private fun GroupCallDarkPreview() {
    PagePreview(
        previewGroupCallModel(GroupCallStage.Talking(sinceMs = 0), people = 5, youHost = true, muted = true),
        darkTheme = true,
        speaking = setOf(0),
    )
}

@Preview
@Composable
private fun GroupCallJoiningPreview() {
    PagePreview(previewGroupCallModel(GroupCallStage.Joining))
}

@Preview
@Composable
private fun GroupCallTooFarPreview() {
    PagePreview(previewGroupCallModel(GroupCallStage.Over(GroupCallOutcome.TooFar)))
}

@Preview
@Composable
private fun GroupCallHostLeftPreview() {
    PagePreview(previewGroupCallModel(GroupCallStage.Over(GroupCallOutcome.HostLeft)), darkTheme = true)
}
