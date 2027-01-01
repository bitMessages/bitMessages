package com.yet1other.bit.ui.screens.call.live

import androidx.compose.runtime.Composable
import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.domain.call.live.LiveCall
import com.yet1other.bit.domain.call.live.LiveCallEnd
import com.yet1other.bit.domain.call.live.LiveCallSound
import com.yet1other.bit.domain.call.live.LiveCallVoice
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.call.live.main.LiveCallComponent.Model
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_live_far_note
import com.yet1other.bit.resources.call_live_first_note
import com.yet1other.bit.resources.call_live_lost
import com.yet1other.bit.resources.call_live_lost_note
import com.yet1other.bit.resources.call_live_muted_note
import com.yet1other.bit.resources.call_live_no_microphone
import com.yet1other.bit.resources.call_live_no_microphone_note
import com.yet1other.bit.resources.call_live_nobody
import com.yet1other.bit.resources.call_live_nobody_note
import com.yet1other.bit.resources.call_live_over
import com.yet1other.bit.resources.call_live_over_taken_note
import com.yet1other.bit.resources.call_live_pause_note
import com.yet1other.bit.resources.call_live_speaks
import com.yet1other.bit.resources.call_live_speaks_note
import com.yet1other.bit.resources.call_live_starting
import com.yet1other.bit.resources.call_live_starting_note
import com.yet1other.bit.resources.call_live_you
import com.yet1other.bit.resources.call_live_you_last
import com.yet1other.bit.resources.call_live_you_note
import com.yet1other.bit.resources.call_question_mesh_text
import com.yet1other.bit.resources.call_question_mesh_title
import com.yet1other.bit.resources.call_strip_live_nobody
import com.yet1other.bit.resources.call_strip_live_speaks
import com.yet1other.bit.resources.call_strip_live_you
import com.yet1other.bit.ui.common.callClock
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.call.component.CallPortraitWords
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** What the page says under the avatar. */
@Composable
internal fun liveCallWords(model: Model, call: LiveCall): CallPortraitWords =
    call.end?.let { endWords(it, model) }
        ?: when (val voice = call.voice) {
            is LiveCallVoice.Nobody -> nobodyWords(voice, model.secondsLeft)
            LiveCallVoice.Starting -> words(Res.string.call_live_starting, Res.string.call_live_starting_note)
            is LiveCallVoice.Mine -> mineWords(model.secondsLeft)
            is LiveCallVoice.Theirs -> theirWords(voice, talkerName(model))
        }

/** What a screen reader says when it changes: [liveCallWords] without a running clock. */
@Composable
internal fun liveCallAnnouncement(model: Model, call: LiveCall): String =
    when {
        call.end != null -> liveCallWords(model, call).run { "$name. $note" }
        call.voice is LiveCallVoice.Mine -> stringResource(Res.string.call_live_you)
        call.voice is LiveCallVoice.Nobody -> nobodyWords(call.voice as LiveCallVoice.Nobody, secondsLeft = 0).name
        else -> liveCallWords(model, call).name
    }

/** On the strip. */
@Composable
internal fun liveCallLine(model: Model, call: LiveCall): String =
    when (call.voice) {
        is LiveCallVoice.Nobody -> stringResource(Res.string.call_strip_live_nobody)
        LiveCallVoice.Starting,
        is LiveCallVoice.Mine -> stringResource(Res.string.call_strip_live_you)
        is LiveCallVoice.Theirs -> stringResource(Res.string.call_strip_live_speaks, talkerName(model))
    }

/** Empty for the moment until they are read. */
@Composable internal fun talkerName(model: Model): String = model.talker?.let { peerNameText(it.name) }.orEmpty()

@Composable
private fun endWords(end: LiveCallEnd, model: Model): CallPortraitWords {
    val over = stringResource(Res.string.call_live_over, callClock(model.seconds))
    return when (end) {
        LiveCallEnd.SoundTaken ->
            CallPortraitWords(over, status = null, stringResource(Res.string.call_live_over_taken_note))
        LiveCallEnd.MeshOff ->
            CallPortraitWords(
                over,
                stringResource(Res.string.call_question_mesh_title),
                stringResource(Res.string.call_question_mesh_text),
            )
    }
}

@Composable
private fun nobodyWords(voice: LiveCallVoice.Nobody, secondsLeft: Int): CallPortraitWords =
    when {
        voice.noMicrophone -> words(Res.string.call_live_no_microphone, Res.string.call_live_no_microphone_note)
        secondsLeft > 0 ->
            CallPortraitWords(
                stringResource(Res.string.call_live_nobody),
                status = null,
                stringResource(Res.string.call_live_pause_note, secondsLeft),
            )
        else -> words(Res.string.call_live_nobody, Res.string.call_live_nobody_note)
    }

/** How long the user speaks, and at the end how long they still can. */
@Composable
private fun mineWords(secondsLeft: Int): CallPortraitWords =
    CallPortraitWords(
        stringResource(Res.string.call_live_you),
        if (secondsLeft in 1..LAST_SECONDS) stringResource(Res.string.call_live_you_last, secondsLeft)
        else callClock((CallLimits.LIVE_TURN_MS / 1000).toInt() - secondsLeft),
        stringResource(Res.string.call_live_you_note),
    )

@Composable
private fun theirWords(voice: LiveCallVoice.Theirs, name: String): CallPortraitWords =
    CallPortraitWords(
        stringResource(
            if (voice.sound == LiveCallSound.Lost) Res.string.call_live_lost else Res.string.call_live_speaks,
            name,
        ),
        status = null,
        when {
            voice.sound == LiveCallSound.Lost -> stringResource(Res.string.call_live_lost_note, name)
            voice.sound == LiveCallSound.OutOfReach -> stringResource(Res.string.call_live_far_note)
            voice.sound == LiveCallSound.Muted -> stringResource(Res.string.call_live_muted_note, name)
            voice.wasFirst -> stringResource(Res.string.call_live_first_note, name)
            else -> stringResource(Res.string.call_live_speaks_note, name)
        },
    )

@Composable
private fun words(name: StringResource, note: StringResource) =
    CallPortraitWords(stringResource(name), status = null, stringResource(note))

/** A Live call where Tamar speaks or did, and Dato and Alex before. */
internal fun previewLiveCallModel(
    voice: LiveCallVoice,
    secondsLeft: Int = 0,
    spokeBefore: Int = 2,
    end: LiveCallEnd? = null,
): Model {
    val before = listOf("Dato", "Alex").mapIndexed { place, name -> previewLivePeer(place + 1, name) }.take(spokeBefore)
    return Model(
        call =
            LiveCall(
                id = 1,
                sinceMs = 0,
                voice = voice,
                spokeBefore = before.map { it.id },
                muted = emptySet(),
                speaker = true,
                end = end,
            ),
        talker = previewLivePeer().takeIf { voice is LiveCallVoice.Theirs },
        spokeBefore = before,
        seconds = 134,
        secondsLeft = secondsLeft,
    )
}

internal fun previewLivePeer(place: Int = 0, name: String = "Tamar"): Peer =
    Peer(
        id = PeerId((place.toLong() shl 56) or 0x2B_3C4D_5E6F_7081),
        nickname = name,
        avatar = Avatar.Letter(color = place),
        verified = false,
        favorite = false,
        blocked = false,
        lastSeen = null,
        known = true,
    )

/** At the end of a turn the clock counts down. */
private const val LAST_SECONDS = 10
