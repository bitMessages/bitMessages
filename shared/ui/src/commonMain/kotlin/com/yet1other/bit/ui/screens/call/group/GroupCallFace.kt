package com.yet1other.bit.ui.screens.call.group

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.yet1other.bit.domain.call.group.GroupCallStage
import com.yet1other.bit.feature.call.group.GroupCallComponent
import com.yet1other.bit.feature.call.group.GroupCallComponent.Model
import com.yet1other.bit.feature.call.group.GroupCallComponent.Person
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_group_end_label
import com.yet1other.bit.resources.call_group_leave_label
import com.yet1other.bit.resources.call_strip_group
import com.yet1other.bit.resources.call_strip_group_label
import com.yet1other.bit.resources.call_strip_weak
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.call.component.CallStrip
import com.yet1other.bit.ui.screens.call.component.CallTile
import com.yet1other.bit.ui.screens.call.component.CallTileStatus
import com.yet1other.bit.ui.screens.call.component.StripMuteButton
import com.yet1other.bit.ui.screens.call.component.microphoneIcon
import com.yet1other.bit.ui.screens.call.overlay.CallFace
import com.yet1other.bit.ui.screens.groups.GroupAvatar
import org.jetbrains.compose.resources.stringResource

/** The call of a group. */
internal class GroupCallFace(private val component: GroupCallComponent, private val model: Model) : CallFace {
    override val isOpen: Boolean
        get() = model.isOpen

    override val hasTile: Boolean
        get() = model.hasTile

    @Composable override fun Page(modifier: Modifier) = GroupCallPage(component, model, modifier)

    @Composable
    override fun Strip() {
        val call = model.call ?: return
        val weak = (call.stage as? GroupCallStage.Talking)?.weak == true
        val speaker = speaker()
        val status = groupCallStatus(model, call.stage)
        CallStrip(
            text =
                when {
                    weak -> stringResource(Res.string.call_strip_weak, model.name)
                    speaker != null ->
                        stringResource(Res.string.call_strip_group, model.name, peerNameText(speaker.peer.name))
                    else -> model.name
                },
            status = status,
            description = stringResource(Res.string.call_strip_group_label, model.name, status),
            weak = weak,
            onClick = component::onOpenClicked,
            onEndClicked = if (call.stage is GroupCallStage.Over) null else component::onLeaveClicked,
            endLabel =
                stringResource(
                    if (call.host == null) Res.string.call_group_end_label else Res.string.call_group_leave_label,
                ),
            speaking = speaker != null,
        ) {
            if (call.stage !is GroupCallStage.Over) StripMuteButton(call.muted, component::onMuteClicked)
        }
    }

    /** With whoever speaks on it. */
    @Composable
    override fun Tile(top: Dp, modifier: Modifier) {
        val call = model.call ?: return
        val speaker = speaker()
        val status = groupCallStatus(model, call.stage)
        CallTile(
            description = stringResource(Res.string.call_strip_group_label, model.name, status),
            onClick = component::onOpenClicked,
            onDropped = component::onTileDropped,
            top = top,
            modifier = modifier,
            speaking = speaker != null,
        ) {
            if (speaker != null) {
                PeerAvatar(speaker.peer.avatar, speaker.peer.name.initial, AppTokens.Spacing.space700)
            } else {
                GroupAvatar(model.name, model.avatar, AppTokens.Spacing.space700)
            }
            CallTileStatus(status, if (call.stage !is GroupCallStage.Over) microphoneIcon(call.muted) else null)
        }
    }

    /** One of the others who speaks now. */
    @Composable
    private fun speaker(): Person? {
        val speaking by component.speaking.collectAsState()
        return model.people.firstOrNull { !it.isYou && it.place in speaking }
    }
}
