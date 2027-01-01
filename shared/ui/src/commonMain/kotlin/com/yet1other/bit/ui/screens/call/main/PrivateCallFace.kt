package com.yet1other.bit.ui.screens.call.main

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.yet1other.bit.domain.call.CallStage
import com.yet1other.bit.feature.call.main.CallComponent
import com.yet1other.bit.feature.call.main.CallComponent.Model
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_strip_label
import com.yet1other.bit.resources.call_strip_weak
import com.yet1other.bit.ui.screens.call.component.CallStrip
import com.yet1other.bit.ui.screens.call.component.CallTile
import com.yet1other.bit.ui.screens.call.component.CallTileStatus
import com.yet1other.bit.ui.screens.call.component.StripMuteButton
import com.yet1other.bit.ui.screens.call.component.microphoneIcon
import com.yet1other.bit.ui.screens.call.overlay.CallFace
import org.jetbrains.compose.resources.stringResource

/** The call between two people. */
internal class PrivateCallFace(private val component: CallComponent, private val model: Model) : CallFace {
    override val isOpen: Boolean
        get() = model.isOpen

    override val hasTile: Boolean
        get() = model.hasTile

    @Composable override fun Page(modifier: Modifier) = CallPage(component, model, modifier)

    @Composable
    override fun Strip() {
        val call = model.call ?: return
        val weak = (call.stage as? CallStage.Talking)?.weak == true
        val name = callName(model)
        val status = callStatus(call.stage, model.seconds)
        CallStrip(
            text = if (weak) stringResource(Res.string.call_strip_weak, name) else name,
            status = status,
            description = stringResource(Res.string.call_strip_label, name, status),
            weak = weak,
            onClick = component::onOpenClicked,
            onEndClicked = if (call.stage is CallStage.Over) null else component::onHangUpClicked,
        ) {
            if (call.stage.runs) StripMuteButton(call.muted, component::onMuteClicked)
        }
    }

    @Composable
    override fun Tile(top: Dp, modifier: Modifier) {
        val call = model.call ?: return
        val status = callStatus(call.stage, model.seconds)
        CallTile(
            description = stringResource(Res.string.call_strip_label, callName(model), status),
            onClick = component::onOpenClicked,
            onDropped = component::onTileDropped,
            top = top,
            modifier = modifier,
        ) {
            CallAvatar(model, AppTokens.Spacing.space700)
            CallTileStatus(status, if (call.stage.runs) microphoneIcon(call.muted) else null)
        }
    }
}
