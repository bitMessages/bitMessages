package com.yet1other.bit.ui.screens.call.question

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.call.question.CallQuestion
import com.yet1other.bit.feature.call.question.CallQuestionComponent
import com.yet1other.bit.feature.call.question.CallWith
import com.yet1other.bit.feature.call.question.PreviewCallQuestionComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.action_open_settings_android
import com.yet1other.bit.resources.action_open_settings_ios
import com.yet1other.bit.resources.call_cancel
import com.yet1other.bit.resources.call_close
import com.yet1other.bit.resources.call_end_label
import com.yet1other.bit.resources.call_group_full
import com.yet1other.bit.resources.call_question_end_confirm
import com.yet1other.bit.resources.call_question_end_text
import com.yet1other.bit.resources.call_question_end_title
import com.yet1other.bit.resources.call_question_full_text
import com.yet1other.bit.resources.call_question_hosting_text
import com.yet1other.bit.resources.call_question_leave_confirm
import com.yet1other.bit.resources.call_question_leave_group_title
import com.yet1other.bit.resources.call_question_leave_host_text
import com.yet1other.bit.resources.call_question_leave_join
import com.yet1other.bit.resources.call_question_leave_live_title
import com.yet1other.bit.resources.call_question_leave_text
import com.yet1other.bit.resources.call_question_leave_title
import com.yet1other.bit.resources.call_question_listen_confirm
import com.yet1other.bit.resources.call_question_listen_text
import com.yet1other.bit.resources.call_question_listen_title
import com.yet1other.bit.resources.call_question_long_confirm
import com.yet1other.bit.resources.call_question_long_text
import com.yet1other.bit.resources.call_question_long_title
import com.yet1other.bit.resources.call_question_mesh_confirm
import com.yet1other.bit.resources.call_question_mesh_text
import com.yet1other.bit.resources.call_question_mesh_title
import com.yet1other.bit.resources.call_question_microphone_confirm
import com.yet1other.bit.resources.call_question_microphone_off_text
import com.yet1other.bit.resources.call_question_microphone_off_title
import com.yet1other.bit.resources.call_question_microphone_text
import com.yet1other.bit.resources.call_question_microphone_title
import com.yet1other.bit.resources.call_question_not_now
import com.yet1other.bit.resources.call_question_open_confirm
import com.yet1other.bit.resources.call_question_open_text
import com.yet1other.bit.resources.call_question_open_title
import com.yet1other.bit.resources.call_question_phone_text
import com.yet1other.bit.resources.call_question_phone_title
import com.yet1other.bit.resources.call_question_range_text
import com.yet1other.bit.resources.call_question_range_title
import com.yet1other.bit.resources.call_question_record
import com.yet1other.bit.resources.call_question_start_battery
import com.yet1other.bit.resources.call_question_start_confirm
import com.yet1other.bit.resources.call_question_start_text
import com.yet1other.bit.resources.call_question_start_title
import com.yet1other.bit.resources.call_question_stay
import com.yet1other.bit.resources.call_question_talk_confirm
import com.yet1other.bit.resources.call_question_talk_text
import com.yet1other.bit.resources.call_question_talk_title
import com.yet1other.bit.resources.call_question_update_text
import com.yet1other.bit.resources.call_question_update_title
import com.yet1other.bit.resources.ic_bluetooth_disabled
import com.yet1other.bit.resources.ic_call
import com.yet1other.bit.resources.ic_group
import com.yet1other.bit.resources.ic_mic
import com.yet1other.bit.resources.ic_mic_off
import com.yet1other.bit.resources.ic_public
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.resources.ic_smartphone
import com.yet1other.bit.ui.common.AppSheetSlot
import com.yet1other.bit.ui.common.isApplePlatform
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.tab.settings.component.settingsButtonShapes
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The sheet of [component], from a component's slot: it goes down on its own once the slot is empty. */
@Composable
internal fun CallQuestionSheet(component: CallQuestionComponent?) {
    AppSheetSlot(component, onDismissRequest = { component?.onDismissed() }) { CallQuestionContent(it) }
}

@Composable
private fun CallQuestionContent(component: CallQuestionComponent, modifier: Modifier = Modifier) {
    val words = component.question.words()
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(64.dp).background(MaterialTheme.colorScheme.secondaryContainer, IconShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(words.icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(AppTokens.Size.iconLarge),
            )
        }
        Text(
            words.title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            words.text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Column(
            Modifier.padding(top = 8.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            words.confirm?.let {
                Button(
                    component::onConfirmClicked,
                    settingsButtonShapes(),
                    Modifier.fillMaxWidth(),
                    colors = if (words.endsForAll) endingColors() else ButtonDefaults.buttonColors(),
                ) {
                    Text(it)
                }
            }
            TextButton(component::onOtherClicked, settingsButtonShapes(), Modifier.fillMaxWidth()) {
                Text(words.other)
            }
        }
    }
}

/** What a sheet says. [confirm] is null where there is nothing to do but to close it. */
private class Words(
    val icon: DrawableResource,
    val title: String,
    val text: String,
    val confirm: String?,
    val other: String,
    /** [confirm] cannot be taken back, and others lose something by it. */
    val endsForAll: Boolean = false,
)

@Composable
private fun endingColors(): ButtonColors =
    ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError)

@Composable
private fun CallQuestion.words(): Words {
    val close = stringResource(Res.string.call_close)
    val notNow = stringResource(Res.string.call_question_not_now)
    return when (this) {
        CallQuestion.Microphone ->
            Words(
                Res.drawable.ic_mic,
                stringResource(Res.string.call_question_microphone_title),
                stringResource(Res.string.call_question_microphone_text),
                stringResource(Res.string.call_question_microphone_confirm),
                notNow,
            )
        CallQuestion.MicrophoneOff ->
            Words(
                Res.drawable.ic_mic_off,
                stringResource(Res.string.call_question_microphone_off_title),
                stringResource(Res.string.call_question_microphone_off_text),
                stringResource(
                    if (isApplePlatform) Res.string.action_open_settings_ios
                    else Res.string.action_open_settings_android,
                ),
                notNow,
            )
        is CallQuestion.NotInRange ->
            Words(
                Res.drawable.ic_radar,
                stringResource(Res.string.call_question_range_title, peerNameText(name)),
                stringResource(Res.string.call_question_range_text),
                stringResource(Res.string.call_question_record),
                close,
            )
        CallQuestion.MeshOff ->
            Words(
                Res.drawable.ic_bluetooth_disabled,
                stringResource(Res.string.call_question_mesh_title),
                stringResource(Res.string.call_question_mesh_text),
                stringResource(Res.string.call_question_mesh_confirm),
                notNow,
            )
        is CallQuestion.NeedsUpdate ->
            Words(
                Res.drawable.ic_smartphone,
                stringResource(Res.string.call_question_update_title, peerNameText(name)),
                stringResource(Res.string.call_question_update_text),
                stringResource(Res.string.call_question_record),
                close,
            )
        CallQuestion.PhoneCannot ->
            Words(
                Res.drawable.ic_smartphone,
                stringResource(Res.string.call_question_phone_title),
                stringResource(Res.string.call_question_phone_text),
                confirm = null,
                close,
            )
        is CallQuestion.Leave -> leaveWords()
        CallQuestion.StillTalking ->
            Words(
                Res.drawable.ic_call,
                stringResource(Res.string.call_question_long_title),
                stringResource(Res.string.call_question_long_text),
                stringResource(Res.string.call_question_long_confirm),
                stringResource(Res.string.call_end_label),
            )
        CallQuestion.StillHosting ->
            Words(
                Res.drawable.ic_call,
                stringResource(Res.string.call_question_long_title),
                stringResource(Res.string.call_question_hosting_text),
                stringResource(Res.string.call_question_long_confirm),
                stringResource(Res.string.call_question_end_confirm),
            )
        is CallQuestion.StartGroup -> startWords()
        CallQuestion.EndForEveryone ->
            Words(
                Res.drawable.ic_call,
                stringResource(Res.string.call_question_end_title),
                stringResource(Res.string.call_question_end_text),
                stringResource(Res.string.call_question_end_confirm),
                stringResource(Res.string.call_question_stay),
                endsForAll = true,
            )
        CallQuestion.Full ->
            Words(
                Res.drawable.ic_group,
                stringResource(Res.string.call_group_full),
                stringResource(Res.string.call_question_full_text, CallLimits.GROUP_PEOPLE),
                confirm = null,
                close,
            )
        CallQuestion.ListenLive ->
            Words(
                Res.drawable.ic_public,
                stringResource(Res.string.call_question_listen_title),
                stringResource(Res.string.call_question_listen_text),
                stringResource(Res.string.call_question_listen_confirm),
                notNow,
            )
        CallQuestion.OpenLive ->
            Words(
                Res.drawable.ic_public,
                stringResource(Res.string.call_question_open_title),
                stringResource(Res.string.call_question_open_text),
                stringResource(Res.string.call_question_open_confirm),
                stringResource(Res.string.call_cancel),
            )
        CallQuestion.TalkLive ->
            Words(
                Res.drawable.ic_public,
                stringResource(Res.string.call_question_talk_title),
                stringResource(Res.string.call_question_talk_text),
                stringResource(Res.string.call_question_talk_confirm),
                notNow,
            )
    }
}

@Composable
private fun CallQuestion.Leave.leaveWords(): Words =
    Words(
        Res.drawable.ic_call,
        when (val with = with) {
            is CallWith.Person -> stringResource(Res.string.call_question_leave_title, peerNameText(with.name))
            is CallWith.Group -> stringResource(Res.string.call_question_leave_group_title, with.name)
            CallWith.Live -> stringResource(Res.string.call_question_leave_live_title)
        },
        stringResource(
            if (endsForAll) Res.string.call_question_leave_host_text else Res.string.call_question_leave_text,
        ),
        stringResource(
            if (joins) Res.string.call_question_leave_join else Res.string.call_question_leave_confirm,
        ),
        stringResource(Res.string.call_question_stay),
        endsForAll = endsForAll,
    )

@Composable
private fun CallQuestion.StartGroup.startWords(): Words {
    val text = stringResource(Res.string.call_question_start_text, CallLimits.GROUP_PEOPLE)
    return Words(
        Res.drawable.ic_call,
        stringResource(Res.string.call_question_start_title, name),
        if (lowBattery) {
            text + "\n\n" + stringResource(Res.string.call_question_start_battery, CallLimits.HOST_BATTERY_PERCENT)
        } else {
            text
        },
        stringResource(Res.string.call_question_start_confirm),
        stringResource(Res.string.call_cancel),
    )
}

private val IconShape = RoundedCornerShape(AppTokens.Corner.largeIncreased)

@Composable
private fun QuestionPreview(question: CallQuestion, darkTheme: Boolean) {
    AppTheme(darkTheme = darkTheme) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            CallQuestionContent(PreviewCallQuestionComponent(question), Modifier.padding(top = 24.dp))
        }
    }
}

@Preview
@Composable
private fun RangeQuestionLightPreview() {
    QuestionPreview(CallQuestion.NotInRange(PeerName("Mariam", "K7Q2")), darkTheme = false)
}

@Preview
@Composable
private fun RangeQuestionDarkPreview() {
    QuestionPreview(CallQuestion.NotInRange(PeerName("Mariam", "K7Q2")), darkTheme = true)
}

@Preview
@Composable
private fun LongCallQuestionPreview() {
    QuestionPreview(CallQuestion.StillTalking, darkTheme = false)
}

@Preview
@Composable
private fun StartGroupCallQuestionPreview() {
    QuestionPreview(CallQuestion.StartGroup("Hike on Saturday", lowBattery = true), darkTheme = false)
}

@Preview
@Composable
private fun EndForEveryoneQuestionPreview() {
    QuestionPreview(CallQuestion.EndForEveryone, darkTheme = true)
}

@Preview
@Composable
private fun TalkLiveQuestionPreview() {
    QuestionPreview(CallQuestion.TalkLive, darkTheme = true)
}
