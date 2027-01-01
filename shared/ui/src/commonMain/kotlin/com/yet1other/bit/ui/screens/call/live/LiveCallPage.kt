package com.yet1other.bit.ui.screens.call.live

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.call.live.LiveCall
import com.yet1other.bit.domain.call.live.LiveCallEnd
import com.yet1other.bit.domain.call.live.LiveCallSound
import com.yet1other.bit.domain.call.live.LiveCallVoice
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.call.live.main.LiveCallComponent
import com.yet1other.bit.feature.call.live.main.LiveCallComponent.Model
import com.yet1other.bit.feature.call.live.main.PreviewLiveCallComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_close
import com.yet1other.bit.resources.call_group_leave
import com.yet1other.bit.resources.call_group_leave_label
import com.yet1other.bit.resources.call_live_again
import com.yet1other.bit.resources.call_live_before
import com.yet1other.bit.resources.call_live_before_label
import com.yet1other.bit.resources.call_live_busy
import com.yet1other.bit.resources.call_live_busy_label
import com.yet1other.bit.resources.call_live_person_label
import com.yet1other.bit.resources.call_live_public
import com.yet1other.bit.resources.call_live_stop
import com.yet1other.bit.resources.call_live_stop_label
import com.yet1other.bit.resources.call_live_talk
import com.yet1other.bit.resources.call_live_talk_label
import com.yet1other.bit.resources.call_live_time
import com.yet1other.bit.resources.call_live_title
import com.yet1other.bit.resources.call_live_wait_label
import com.yet1other.bit.resources.call_live_weak
import com.yet1other.bit.resources.ic_call_end_filled
import com.yet1other.bit.resources.ic_call_filled
import com.yet1other.bit.resources.ic_mic
import com.yet1other.bit.resources.ic_mic_filled
import com.yet1other.bit.resources.ic_public
import com.yet1other.bit.resources.ic_stop_filled
import com.yet1other.bit.resources.ic_warning
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.callClock
import com.yet1other.bit.ui.common.isLargeText
import com.yet1other.bit.ui.common.peerNameSpoken
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.call.component.CallButton
import com.yet1other.bit.ui.screens.call.component.CallButtonDefaults
import com.yet1other.bit.ui.screens.call.component.CallButtonKind
import com.yet1other.bit.ui.screens.call.component.CallChip
import com.yet1other.bit.ui.screens.call.component.CallDock
import com.yet1other.bit.ui.screens.call.component.CallDockDefaults
import com.yet1other.bit.ui.screens.call.component.CallPageFrame
import com.yet1other.bit.ui.screens.call.component.CallPortrait
import com.yet1other.bit.ui.screens.call.component.HaloMotion
import com.yet1other.bit.ui.screens.call.component.SpeakerButton
import com.yet1other.bit.ui.screens.call.component.callControlColor
import com.yet1other.bit.ui.screens.tab.settings.component.settingsButtonShapes
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The page of the Live call: whoever speaks, who spoke before, and the button that takes the floor. */
@Composable
internal fun LiveCallPage(component: LiveCallComponent, model: Model, modifier: Modifier = Modifier) {
    val call = model.call ?: return
    BoxWithConstraints(modifier) { LiveCallPage(component, model, call, isLow = maxHeight < RoomForTitle) }
}

/** [isLow]: the window of a phone on its side, where the page has room only for what matters most. */
@Composable
private fun LiveCallPage(component: LiveCallComponent, model: Model, call: LiveCall, isLow: Boolean) {
    val tint = MaterialTheme.colorScheme.tertiaryContainer
    val loud = component.loudness.collectAsState()
    val smoothLoud = animateFloatAsState(loud.value, rememberAppMotion().fastSpatial())
    CallPageFrame(
        tint = tint,
        hasTopButtons = call.end == null,
        onMinimize = component::onMinimizeClicked,
        onChat = component::onChatClicked,
        announcement = liveCallAnnouncement(model, call),
        title = { if (isLow) PublicChip() else TitlePill(model.seconds) },
    ) {
        if (call.end == null && !isLow) PublicChip(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        val spokeBefore = model.spokeBefore.takeIf { call.end == null && it.isNotEmpty() }
        val isNarrow = isLow || isLargeText
        CallPortrait(
            liveCallWords(model, call),
            tint = tint,
            motion = if (call.isHeard) HaloMotion.Talking else HaloMotion.Still,
            loudness = { smoothLoud.value },
            modifier = Modifier.weight(1f),
            chip = if (call.isWeak) ({ WeakChip() }) else null,
            footer =
                spokeBefore?.takeIf { isNarrow }?.let { people -> { SpokeBefore(people, component::onPersonClicked) } },
        ) { size ->
            val talker = model.talker
            if (talker == null) LiveSign(size) else Talker(talker, size) { component.onPersonClicked(talker.id) }
        }
        val bottom = Modifier.widthIn(max = CallDockDefaults.MaxWidth)
        if (call.end == null) {
            if (spokeBefore != null && !isNarrow) {
                SpokeBefore(
                    spokeBefore,
                    component::onPersonClicked,
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    Alignment.CenterHorizontally,
                )
            }
            Controls(component, model, call, bottom)
        } else {
            AfterCall(component, bottom)
        }
    }
}

/** Somebody is heard, here or nearby, so the halo follows a voice. */
private val LiveCall.isHeard: Boolean
    get() =
        when (val voice = voice) {
            is LiveCallVoice.Nobody,
            LiveCallVoice.Starting -> false
            is LiveCallVoice.Mine -> end == null
            is LiveCallVoice.Theirs ->
                end == null && (voice.sound == LiveCallSound.Good || voice.sound == LiveCallSound.Weak)
        }

internal val LiveCall.isWeak: Boolean
    get() = end == null && (voice as? LiveCallVoice.Theirs)?.sound == LiveCallSound.Weak

/** "Live", and under it how long the user listens. */
@Composable
private fun TitlePill(seconds: Int) {
    Surface(shape = RoundedCornerShape(24.dp), color = callControlColor()) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(Res.string.call_live_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(Res.string.call_live_time, callClock(seconds)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PublicChip(modifier: Modifier = Modifier) {
    CallChip(Res.drawable.ic_public, stringResource(Res.string.call_live_public), modifier)
}

@Composable
private fun WeakChip() {
    CallChip(Res.drawable.ic_warning, stringResource(Res.string.call_live_weak), bad = true)
}

/** In place of an avatar: nobody speaks, or the user does. */
@Composable
private fun LiveSign(size: Dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(
            painterResource(Res.drawable.ic_call_filled),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.size(size / 2),
        )
    }
}

@Composable
private fun Talker(peer: Peer, size: Dp, onClick: () -> Unit) {
    val label = stringResource(Res.string.call_live_person_label, peerNameSpoken(peer.name))
    PeerAvatar(
        peer.avatar,
        peer.name.initial,
        size,
        Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics {
            contentDescription = label
        },
    )
}

@Composable
private fun SpokeBefore(
    people: List<Peer>,
    onPersonClicked: (PeerId) -> Unit,
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.Start,
) {
    Column(
        modifier,
        horizontalAlignment = alignment,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(Res.string.call_live_before),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clearAndSetSemantics {}, // Every button says it.
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            people.forEach { person -> key(person.id.value) { PersonPill(person) { onPersonClicked(person.id) } } }
        }
    }
}

@Composable
private fun PersonPill(peer: Peer, onClick: () -> Unit) {
    val label = stringResource(Res.string.call_live_before_label, peerNameSpoken(peer.name))
    Surface(
        onClick = onClick,
        modifier =
            Modifier.clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick {
                    onClick()
                    true
                }
            },
        shape = CircleShape,
        color = callControlColor(),
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).widthIn(max = 180.dp).padding(start = 8.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PeerAvatar(peer.avatar, peer.name.initial, 32.dp)
            Text(
                peerNameText(peer.name),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Controls(component: LiveCallComponent, model: Model, call: LiveCall, modifier: Modifier = Modifier) {
    CallDock(modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp)) {
        SpeakerButton(call.speaker, component::onSpeakerClicked)
        FloorButton(component, model, call.voice)
        CallButton(
            Res.drawable.ic_call_end_filled,
            stringResource(Res.string.call_group_leave),
            CallButtonKind.End,
            component::onLeaveClicked,
            description = stringResource(Res.string.call_group_leave_label),
        )
    }
}

/** Talk, and Stop while the user speaks. It is off while somebody else speaks, and for a moment after a turn. */
@Composable
private fun FloorButton(component: LiveCallComponent, model: Model, voice: LiveCallVoice) {
    val waits = stringResource(Res.string.call_live_wait_label)
    val talk = stringResource(Res.string.call_live_talk)
    when (voice) {
        is LiveCallVoice.Mine ->
            BigButton(
                Res.drawable.ic_stop_filled,
                stringResource(Res.string.call_live_stop),
                stringResource(Res.string.call_live_stop_label),
                enabled = true,
                component::onStopClicked,
            )
        is LiveCallVoice.Theirs ->
            BigButton(
                Res.drawable.ic_mic,
                stringResource(Res.string.call_live_busy),
                stringResource(Res.string.call_live_busy_label, talkerName(model)),
                enabled = false,
                component::onTalkClicked,
            )
        LiveCallVoice.Starting -> BigButton(Res.drawable.ic_mic, talk, waits, enabled = false, component::onTalkClicked)
        is LiveCallVoice.Nobody -> {
            val isFree = model.secondsLeft == 0
            BigButton(
                if (isFree) Res.drawable.ic_mic_filled else Res.drawable.ic_mic,
                talk,
                if (isFree) stringResource(Res.string.call_live_talk_label) else waits,
                isFree,
                component::onTalkClicked,
            )
        }
    }
}

@Composable
private fun BigButton(
    icon: DrawableResource,
    label: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    CallButton(
        icon,
        label,
        CallButtonKind.Talk,
        onClick,
        size = CallButtonDefaults.Big,
        description = description,
        enabled = enabled,
    )
}

@Composable
private fun AfterCall(component: LiveCallComponent, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Button(component::onAgainClicked, settingsButtonShapes(), Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.call_live_again))
        }
        TextButton(component::onCloseClicked, settingsButtonShapes(), Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.call_close))
        }
    }
}

private val RoomForTitle = 480.dp

@Composable
private fun PagePreview(model: Model, darkTheme: Boolean = false) {
    AppTheme(darkTheme = darkTheme) { LiveCallPage(PreviewLiveCallComponent(model), model) }
}

private fun theirs(sound: LiveCallSound, wasFirst: Boolean = false) =
    LiveCallVoice.Theirs(previewLivePeer().id, sound, wasFirst)

@Preview
@Composable
private fun LiveCallNobodyLightPreview() {
    PagePreview(previewLiveCallModel(LiveCallVoice.Nobody(pauseUntilMs = 0), spokeBefore = 0))
}

@Preview
@Composable
private fun LiveCallTheirsLightPreview() {
    PagePreview(previewLiveCallModel(theirs(LiveCallSound.Good)))
}

@Preview
@Composable
private fun LiveCallMineDarkPreview() {
    PagePreview(previewLiveCallModel(LiveCallVoice.Mine(untilMs = 0), secondsLeft = 48), darkTheme = true)
}

@Preview
@Composable
private fun LiveCallWeakDarkPreview() {
    PagePreview(previewLiveCallModel(theirs(LiveCallSound.Weak, wasFirst = true)), darkTheme = true)
}

@Preview
@Composable
private fun LiveCallOverPreview() {
    PagePreview(previewLiveCallModel(LiveCallVoice.Nobody(pauseUntilMs = 0), end = LiveCallEnd.SoundTaken))
}
