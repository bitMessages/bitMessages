package com.yet1other.bit.ui.screens.call.live

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.call.live.LiveCallVoice
import com.yet1other.bit.feature.call.live.main.LiveCallComponent
import com.yet1other.bit.feature.call.live.main.LiveCallComponent.Model
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_group_leave_label
import com.yet1other.bit.resources.call_live_stop_label
import com.yet1other.bit.resources.call_strip_live_label
import com.yet1other.bit.resources.call_strip_weak
import com.yet1other.bit.resources.call_tile_live
import com.yet1other.bit.resources.call_tile_live_you
import com.yet1other.bit.resources.ic_call_filled
import com.yet1other.bit.resources.ic_graphic_eq_filled
import com.yet1other.bit.resources.ic_mic
import com.yet1other.bit.resources.ic_public
import com.yet1other.bit.resources.ic_stop_filled
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.callClock
import com.yet1other.bit.ui.screens.call.component.CallStrip
import com.yet1other.bit.ui.screens.call.component.CallTile
import com.yet1other.bit.ui.screens.call.component.CallTileStatus
import com.yet1other.bit.ui.screens.call.component.StripButton
import com.yet1other.bit.ui.screens.call.component.callControlColor
import com.yet1other.bit.ui.screens.call.overlay.CallFace
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The Live call. */
internal class LiveCallFace(private val component: LiveCallComponent, private val model: Model) : CallFace {
    override val isOpen: Boolean
        get() = model.isOpen

    override val hasTile: Boolean
        get() = model.hasTile

    @Composable override fun Page(modifier: Modifier) = LiveCallPage(component, model, modifier)

    /** Talk is on the page only: nobody should be heard by a slip of a finger. */
    @Composable
    override fun Strip() {
        val call = model.call ?: return
        val line = liveCallLine(model, call)
        val clock = callClock(model.seconds)
        CallStrip(
            text = if (call.isWeak) stringResource(Res.string.call_strip_weak, talkerName(model)) else line,
            status = clock,
            description = stringResource(Res.string.call_strip_live_label, line, clock),
            weak = call.isWeak,
            onClick = component::onOpenClicked,
            onEndClicked = component::onLeaveClicked,
            endLabel = stringResource(Res.string.call_group_leave_label),
            speaking = call.voice is LiveCallVoice.Theirs || call.voice is LiveCallVoice.Mine,
            color = MaterialTheme.colorScheme.tertiary,
            contentColor = MaterialTheme.colorScheme.onTertiary,
        ) {
            if (call.voice is LiveCallVoice.Mine) {
                StripButton(
                    Res.drawable.ic_stop_filled,
                    stringResource(Res.string.call_live_stop_label),
                    component::onStopClicked,
                )
            }
        }
    }

    @Composable
    override fun Tile(top: Dp, modifier: Modifier) {
        val call = model.call ?: return
        val talker = model.talker
        CallTile(
            description =
                stringResource(
                    Res.string.call_strip_live_label,
                    liveCallLine(model, call),
                    callClock(model.seconds),
                ),
            onClick = component::onOpenClicked,
            onDropped = component::onTileDropped,
            top = top,
            modifier = modifier,
            speaking = talker != null,
            color = if (talker == null) MaterialTheme.colorScheme.tertiaryContainer else callControlColor(),
        ) {
            if (talker != null) {
                PeerAvatar(talker.avatar, talker.name.initial, AppTokens.Spacing.space700)
                CallTileStatus(
                    talkerName(model),
                    Res.drawable.ic_graphic_eq_filled,
                    Modifier.padding(horizontal = 8.dp),
                )
            } else {
                Box(Modifier.size(AppTokens.Spacing.space700), contentAlignment = Alignment.Center) {
                    Icon(painterResource(Res.drawable.ic_call_filled), contentDescription = null, Modifier.size(32.dp))
                }
                val isMine = call.voice is LiveCallVoice.Mine
                CallTileStatus(
                    stringResource(if (isMine) Res.string.call_tile_live_you else Res.string.call_tile_live),
                    if (isMine) Res.drawable.ic_mic else Res.drawable.ic_public,
                )
            }
        }
    }
}
