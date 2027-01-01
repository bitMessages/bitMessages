package com.yet1other.bit.ui.screens.call.group

import androidx.compose.runtime.Composable
import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.domain.call.group.GroupCall
import com.yet1other.bit.domain.call.group.GroupCallOutcome
import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.call.group.GroupCallComponent.Model
import com.yet1other.bit.feature.call.group.GroupCallComponent.Person
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_chip_weak
import com.yet1other.bit.resources.call_group_crowded
import com.yet1other.bit.resources.call_group_full
import com.yet1other.bit.resources.call_group_looking
import com.yet1other.bit.resources.call_group_new
import com.yet1other.bit.resources.call_group_note_cannot
import com.yet1other.bit.resources.call_group_note_crowded
import com.yet1other.bit.resources.call_group_note_host_gone
import com.yet1other.bit.resources.call_group_note_host_left
import com.yet1other.bit.resources.call_group_note_taken
import com.yet1other.bit.resources.call_group_note_too_far
import com.yet1other.bit.resources.call_group_too_far
import com.yet1other.bit.resources.call_group_try_again
import com.yet1other.bit.resources.call_question_full_text
import com.yet1other.bit.resources.call_status_connecting
import com.yet1other.bit.resources.call_status_ended
import com.yet1other.bit.resources.call_status_lost
import com.yet1other.bit.resources.call_status_not_started
import com.yet1other.bit.resources.call_status_talking
import com.yet1other.bit.ui.common.callClock
import com.yet1other.bit.ui.common.peerNameText
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** What the call waits for, its clock, or how it ended. */
@Composable
internal fun groupCallStatus(model: Model, stage: GroupCallStage): String =
    if (stage is GroupCallStage.Talking) callClock(model.seconds) else groupCallAnnouncement(model, stage)

/** [groupCallStatus] without the running clock. */
@Composable
internal fun groupCallAnnouncement(model: Model, stage: GroupCallStage): String =
    when (stage) {
        GroupCallStage.Joining ->
            model.host?.let { stringResource(Res.string.call_group_looking, peerNameText(it)) }
                ?: stringResource(Res.string.call_status_connecting)
        GroupCallStage.Connecting -> stringResource(Res.string.call_status_connecting)
        is GroupCallStage.Talking ->
            stringResource(if (stage.weak) Res.string.call_chip_weak else Res.string.call_status_talking)
        is GroupCallStage.Over ->
            when (stage.outcome) {
                GroupCallOutcome.Left,
                GroupCallOutcome.HostLeft,
                GroupCallOutcome.Taken -> stringResource(Res.string.call_status_ended, callClock(model.seconds))
                GroupCallOutcome.HostGone -> stringResource(Res.string.call_status_lost)
                GroupCallOutcome.TooFar -> stringResource(Res.string.call_group_too_far, hostName(model))
                GroupCallOutcome.Full -> stringResource(Res.string.call_group_full)
                GroupCallOutcome.Crowded -> stringResource(Res.string.call_group_crowded)
                GroupCallOutcome.Cannot -> stringResource(Res.string.call_status_not_started)
            }
    }

/** Once it is over: why, or what to do about it. */
@Composable
internal fun groupCallNote(model: Model, outcome: GroupCallOutcome): String? =
    when (outcome) {
        GroupCallOutcome.Left -> null
        GroupCallOutcome.HostLeft -> stringResource(Res.string.call_group_note_host_left, hostName(model))
        GroupCallOutcome.HostGone -> stringResource(Res.string.call_group_note_host_gone, hostName(model))
        GroupCallOutcome.TooFar -> stringResource(Res.string.call_group_note_too_far)
        GroupCallOutcome.Full -> stringResource(Res.string.call_question_full_text, CallLimits.GROUP_PEOPLE)
        GroupCallOutcome.Crowded -> stringResource(Res.string.call_group_note_crowded, hostName(model))
        GroupCallOutcome.Taken -> stringResource(Res.string.call_group_note_taken)
        GroupCallOutcome.Cannot -> stringResource(Res.string.call_group_note_cannot)
    }

/** Of the button that calls again. Null: there is nothing to do but to close the page. */
internal val GroupCallOutcome.again: StringResource?
    get() =
        when (this) {
            GroupCallOutcome.Left -> null
            GroupCallOutcome.HostLeft,
            GroupCallOutcome.HostGone -> Res.string.call_group_new
            GroupCallOutcome.TooFar,
            GroupCallOutcome.Full,
            GroupCallOutcome.Crowded,
            GroupCallOutcome.Taken,
            GroupCallOutcome.Cannot -> Res.string.call_group_try_again
        }

/** Empty for the moment until they are read. */
@Composable private fun hostName(model: Model): String = model.host?.let { peerNameText(it) }.orEmpty()

/** A call of [people], the first of whom hosts it, or this phone if [youHost]. */
internal fun previewGroupCallModel(
    stage: GroupCallStage,
    people: Int = 4,
    youHost: Boolean = false,
    muted: Boolean = false,
): Model {
    val names = listOf("Anna", "Mariam", "Daniel", "Nino", "Alex").take(people - 1) + "You"
    val everybody = names.mapIndexed { place, name ->
        val isYou = place == names.lastIndex
        Person(place, previewPeer(place, name), isYou, isHost = if (youHost) isYou else place == 0)
    }
    val host = everybody.first { it.isHost }.peer
    return Model(
        call =
            GroupCall(
                id = 1,
                chat = ChatId(1),
                host = if (youHost) null else host.id,
                stage = stage,
                people = everybody.associate { it.place to it.peer.id },
                muted = muted,
                speaker = true,
            ),
        name = "Hike on Saturday",
        avatar = Avatar.Letter(color = 4),
        people = everybody,
        host = if (youHost) null else host.name,
        seconds = 134,
    )
}

private fun previewPeer(place: Int, name: String): Peer =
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
