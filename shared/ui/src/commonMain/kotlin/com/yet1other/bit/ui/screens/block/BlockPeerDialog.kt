package com.yet1other.bit.ui.screens.block

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.block.BlockPeerComponent
import com.yet1other.bit.feature.block.PreviewBlockPeerComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.groups_block_note
import com.yet1other.bit.ui.common.ConfirmDialog
import com.yet1other.bit.ui.common.peerNameText
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * "Block Sam?" (Profile.dc.html "block-confirm"): the block icon, what it does and what it does not (ADR-060), Cancel
 * and Block in the error colour. Cancel, the scrim and back call [BlockPeerComponent.onCancelClicked].
 */
@Composable
internal fun BlockPeerDialog(component: BlockPeerComponent) {
    val model by component.model.subscribeAsState()
    val name = peerNameText(model.name)
    ConfirmDialog(
        title = stringResource(Res.string.profile_block_title, name),
        text = stringResource(Res.string.profile_block_body, name),
        icon = painterResource(Res.drawable.ic_block),
        confirmLabel = stringResource(Res.string.profile_block_confirm),
        onConfirm = component::onBlockClicked,
        onDismissRequest = component::onCancelClicked,
        destructive = true,
        confirmEnabled = model.canBlock,
        extra =
            if (model.sharesGroup) {
                {
                    Text(
                        stringResource(Res.string.groups_block_note),
                        modifier = Modifier.padding(top = AppTokens.Spacing.space100),
                    )
                }
            } else {
                null
            },
    )
}

@Preview
@Composable
private fun BlockPeerLightPreview() {
    AppTheme(darkTheme = false) { BlockPeerDialog(PreviewBlockPeerComponent()) }
}

@Preview
@Composable
private fun BlockPeerDarkPreview() {
    AppTheme(darkTheme = true) { BlockPeerDialog(PreviewBlockPeerComponent(PeerName(null, "7C41"))) }
}
