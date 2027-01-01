package com.yet1other.bit.ui.screens.call.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.yet1other.bit.domain.call.Call
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.call.main.CallComponent.Model
import com.yet1other.bit.resources.IdentityColors
import com.yet1other.bit.resources.LocalDarkTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_chip_weak
import com.yet1other.bit.resources.call_note_busy
import com.yet1other.bit.resources.call_note_lost
import com.yet1other.bit.resources.call_note_lost_early
import com.yet1other.bit.resources.call_note_no_answer
import com.yet1other.bit.resources.call_note_not_started
import com.yet1other.bit.resources.call_status_busy
import com.yet1other.bit.resources.call_status_calling
import com.yet1other.bit.resources.call_status_connecting
import com.yet1other.bit.resources.call_status_declined
import com.yet1other.bit.resources.call_status_ended
import com.yet1other.bit.resources.call_status_incoming
import com.yet1other.bit.resources.call_status_lost
import com.yet1other.bit.resources.call_status_no_answer
import com.yet1other.bit.resources.call_status_not_started
import com.yet1other.bit.resources.call_status_talking
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.callClock
import com.yet1other.bit.ui.common.callLengthText
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.call.component.HaloMotion
import kotlin.time.Duration.Companion.seconds
import org.jetbrains.compose.resources.stringResource

/** They are called, or talk. */
internal val CallStage.runs: Boolean
    get() = this == CallStage.Calling || this == CallStage.Connecting || this is CallStage.Talking

internal val CallStage.haloMotion: HaloMotion
    get() =
        when (this) {
            CallStage.Calling,
            CallStage.Incoming -> HaloMotion.Ringing
            is CallStage.Talking -> if (weak) HaloMotion.Still else HaloMotion.Talking
            CallStage.Connecting,
            is CallStage.Over -> HaloMotion.Still
        }

/** Empty for the moment until the person is read. */
@Composable internal fun callName(model: Model): String = model.peer?.let { peerNameText(it.name) }.orEmpty()

/** Under the name, and in the strip: what the call waits for, or its clock. */
@Composable
internal fun callStatus(stage: CallStage, seconds: Int): String =
    if (stage is CallStage.Talking) callClock(seconds) else callAnnouncement(stage, seconds)

/** [callStatus] without the running clock. */
@Composable
internal fun callAnnouncement(stage: CallStage, seconds: Int): String =
    when (stage) {
        CallStage.Calling -> stringResource(Res.string.call_status_calling)
        CallStage.Incoming -> stringResource(Res.string.call_status_incoming)
        CallStage.Connecting -> stringResource(Res.string.call_status_connecting)
        is CallStage.Talking ->
            stringResource(if (stage.weak) Res.string.call_chip_weak else Res.string.call_status_talking)
        is CallStage.Over ->
            when (stage.outcome) {
                CallOutcome.Ended -> stringResource(Res.string.call_status_ended, callClock(seconds))
                CallOutcome.NoAnswer -> stringResource(Res.string.call_status_no_answer)
                CallOutcome.Declined -> stringResource(Res.string.call_status_declined)
                CallOutcome.Busy -> stringResource(Res.string.call_status_busy)
                CallOutcome.Cannot -> stringResource(Res.string.call_status_not_started)
                CallOutcome.Lost -> stringResource(Res.string.call_status_lost)
            }
    }

/** Once it is over: why, or what to do about it. */
@Composable
internal fun callNote(model: Model, stage: CallStage): String? =
    when ((stage as? CallStage.Over)?.outcome) {
        CallOutcome.NoAnswer -> stringResource(Res.string.call_note_no_answer, callName(model))
        CallOutcome.Busy -> stringResource(Res.string.call_note_busy)
        CallOutcome.Cannot -> stringResource(Res.string.call_note_not_started)
        CallOutcome.Lost ->
            if (stage.seconds == 0) stringResource(Res.string.call_note_lost_early)
            else stringResource(Res.string.call_note_lost, callLengthText(stage.seconds.seconds))
        CallOutcome.Ended,
        CallOutcome.Declined,
        null -> null
    }

/** The colour of the person, behind the whole page. */
@Composable
internal fun Model.tint(): Color =
    IdentityColors.of((peer?.id ?: call?.peer)?.colorIndex ?: 0, LocalDarkTheme.current).container

@Composable
internal fun CallAvatar(model: Model, size: Dp, modifier: Modifier = Modifier) {
    val peer = model.peer
    if (peer == null) Box(modifier.size(size)) else PeerAvatar(peer.avatar, peer.name.initial, size, modifier)
}

internal fun previewCallModel(stage: CallStage, muted: Boolean = false, seconds: Int = 0): Model {
    val id = PeerId(0x1A2B_3C4D_5E6F_7081)
    return Model(
        call = Call(id = 1, peer = id, outgoing = true, stage = stage, muted = muted, speaker = true),
        peer =
            Peer(
                id = id,
                nickname = "Mariam",
                avatar = Avatar.Letter(color = 2),
                verified = false,
                favorite = false,
                blocked = false,
                lastSeen = null,
                known = true,
            ),
        seconds = seconds,
    )
}
