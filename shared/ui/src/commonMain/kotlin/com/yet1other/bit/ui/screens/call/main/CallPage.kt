package com.yet1other.bit.ui.screens.call.main

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.call.Call
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.feature.call.main.CallComponent
import com.yet1other.bit.feature.call.main.CallComponent.Model
import com.yet1other.bit.feature.call.main.PreviewCallComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_accept
import com.yet1other.bit.resources.call_again
import com.yet1other.bit.resources.call_cancel
import com.yet1other.bit.resources.call_cancel_label
import com.yet1other.bit.resources.call_chip_encrypted
import com.yet1other.bit.resources.call_chip_muted
import com.yet1other.bit.resources.call_chip_weak
import com.yet1other.bit.resources.call_close
import com.yet1other.bit.resources.call_decline
import com.yet1other.bit.resources.call_end
import com.yet1other.bit.resources.call_end_label
import com.yet1other.bit.resources.call_reply
import com.yet1other.bit.resources.call_send_voice
import com.yet1other.bit.resources.ic_call_end_filled
import com.yet1other.bit.resources.ic_call_filled
import com.yet1other.bit.resources.ic_chat_bubble
import com.yet1other.bit.resources.ic_lock
import com.yet1other.bit.resources.ic_mic
import com.yet1other.bit.resources.ic_mic_off
import com.yet1other.bit.resources.ic_warning
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.call.component.CallButton
import com.yet1other.bit.ui.screens.call.component.CallButtonDefaults
import com.yet1other.bit.ui.screens.call.component.CallButtonKind
import com.yet1other.bit.ui.screens.call.component.CallChip
import com.yet1other.bit.ui.screens.call.component.CallDock
import com.yet1other.bit.ui.screens.call.component.CallDockDefaults
import com.yet1other.bit.ui.screens.call.component.CallPageFrame
import com.yet1other.bit.ui.screens.call.component.CallPortrait
import com.yet1other.bit.ui.screens.call.component.CallPortraitWords
import com.yet1other.bit.ui.screens.call.component.MicrophoneButton
import com.yet1other.bit.ui.screens.call.component.SpeakerButton
import com.yet1other.bit.ui.screens.tab.settings.component.settingsButtonShapes
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The page of a call between two people, over the whole app (Call8 canvas). */
@Composable
internal fun CallPage(component: CallComponent, model: Model, modifier: Modifier = Modifier) {
    val call = model.call ?: return
    val stage = call.stage
    val loud = component.loudness.collectAsState()
    val smoothLoud = animateFloatAsState(loud.value, rememberAppMotion().fastSpatial())
    CallPageFrame(
        tint = model.tint(),
        hasTopButtons = stage.runs,
        onMinimize = component::onMinimizeClicked,
        onChat = component::onChatClicked,
        announcement = callAnnouncement(stage, model.seconds),
        modifier = modifier,
    ) {
        CallPortrait(
            CallPortraitWords(callName(model), callStatus(stage, model.seconds), callNote(model, stage)),
            tint = model.tint(),
            motion = stage.haloMotion,
            loudness = { smoothLoud.value },
            modifier = Modifier.weight(1f),
            chip = if (stage is CallStage.Over) null else ({ Chip(call) }),
        ) { size ->
            CallAvatar(model, size)
        }
        Actions(component, call, Modifier.widthIn(max = CallDockDefaults.MaxWidth))
    }
}

/** One at a time: what is wrong goes before what is fine. */
@Composable
private fun Chip(call: Call) {
    val talking = call.stage as? CallStage.Talking
    when {
        talking?.weak == true ->
            CallChip(Res.drawable.ic_warning, stringResource(Res.string.call_chip_weak), bad = true)
        talking != null && call.muted -> CallChip(Res.drawable.ic_mic_off, stringResource(Res.string.call_chip_muted))
        else -> CallChip(Res.drawable.ic_lock, stringResource(Res.string.call_chip_encrypted))
    }
}

@Composable
private fun Actions(component: CallComponent, call: Call, modifier: Modifier = Modifier) {
    when (val stage = call.stage) {
        CallStage.Incoming -> AnswerButtons(component, modifier)
        is CallStage.Over -> if (stage.outcome != CallOutcome.Ended) AfterCall(component, modifier)
        CallStage.Calling,
        CallStage.Connecting,
        is CallStage.Talking ->
            CallDock(modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                SpeakerButton(call.speaker, component::onSpeakerClicked)
                MicrophoneButton(call.muted, component::onMuteClicked)
                val calling = stage == CallStage.Calling
                CallButton(
                    Res.drawable.ic_call_end_filled,
                    stringResource(if (calling) Res.string.call_cancel else Res.string.call_end),
                    CallButtonKind.End,
                    component::onHangUpClicked,
                    description =
                        stringResource(if (calling) Res.string.call_cancel_label else Res.string.call_end_label),
                )
            }
    }
}

@Composable
private fun AnswerButtons(component: CallComponent, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        TextButton(
            component::onChatClicked,
            settingsButtonShapes(),
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        ) {
            Icon(painterResource(Res.drawable.ic_chat_bubble), contentDescription = null, Modifier.size(20.dp))
            Text(stringResource(Res.string.call_reply), Modifier.padding(start = 8.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            CallButton(
                Res.drawable.ic_call_end_filled,
                stringResource(Res.string.call_decline),
                CallButtonKind.End,
                component::onHangUpClicked,
                size = CallButtonDefaults.Wide,
            )
            CallButton(
                Res.drawable.ic_call_filled,
                stringResource(Res.string.call_accept),
                CallButtonKind.Accept,
                component::onAcceptClicked,
                size = CallButtonDefaults.Wide,
            )
        }
    }
}

/** Nobody answered, or it broke off. */
@Composable
private fun AfterCall(component: CallComponent, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Button(component::onCallAgainClicked, settingsButtonShapes(), Modifier.fillMaxWidth()) {
            Icon(painterResource(Res.drawable.ic_call_filled), contentDescription = null, Modifier.size(20.dp))
            Text(stringResource(Res.string.call_again), Modifier.padding(start = 8.dp))
        }
        FilledTonalButton(component::onVoiceMessageClicked, settingsButtonShapes(), Modifier.fillMaxWidth()) {
            Icon(painterResource(Res.drawable.ic_mic), contentDescription = null, Modifier.size(20.dp))
            Text(stringResource(Res.string.call_send_voice), Modifier.padding(start = 8.dp))
        }
        TextButton(component::onCloseClicked, settingsButtonShapes(), Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.call_close))
        }
    }
}

@Composable
private fun PagePreview(stage: CallStage, darkTheme: Boolean = false, muted: Boolean = false, seconds: Int = 0) {
    AppTheme(darkTheme = darkTheme) {
        val model = previewCallModel(stage, muted, seconds)
        CallPage(PreviewCallComponent(model), model)
    }
}

@Preview
@Composable
private fun CallTalkingLightPreview() {
    PagePreview(CallStage.Talking(sinceMs = 0), seconds = 134)
}

@Preview
@Composable
private fun CallTalkingDarkPreview() {
    PagePreview(CallStage.Talking(sinceMs = 0), darkTheme = true, muted = true, seconds = 134)
}

@Preview
@Composable
private fun CallWeakPreview() {
    PagePreview(CallStage.Talking(sinceMs = 0, weak = true), seconds = 134)
}

@Preview
@Composable
private fun CallIncomingLightPreview() {
    PagePreview(CallStage.Incoming)
}

@Preview
@Composable
private fun CallIncomingDarkPreview() {
    PagePreview(CallStage.Incoming, darkTheme = true)
}

@Preview
@Composable
private fun CallNoAnswerPreview() {
    PagePreview(CallStage.Over(CallOutcome.NoAnswer, seconds = 0))
}
