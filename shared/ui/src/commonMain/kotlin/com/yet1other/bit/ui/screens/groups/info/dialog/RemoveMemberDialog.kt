package com.yet1other.bit.ui.screens.groups.info.dialog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.Preview
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.groups.info.remove.PreviewRemoveMemberComponent
import com.yet1other.bit.feature.groups.info.remove.RemoveMemberComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.groups_remove_body
import com.yet1other.bit.resources.groups_remove_confirm
import com.yet1other.bit.resources.groups_remove_title
import com.yet1other.bit.resources.ic_person_remove
import com.yet1other.bit.ui.common.ConfirmDialog
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.groups.NotSavedLine
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** "Remove Sam?" (ADR-061). */
@Composable
internal fun RemoveMemberDialog(component: RemoveMemberComponent) {
    val model by component.model.subscribeAsState()
    val name = peerNameText(model.name)
    ConfirmDialog(
        title = stringResource(Res.string.groups_remove_title, name),
        text = stringResource(Res.string.groups_remove_body, name),
        icon = painterResource(Res.drawable.ic_person_remove),
        confirmLabel = stringResource(Res.string.groups_remove_confirm),
        onConfirm = component::onRemoveClicked,
        onDismissRequest = component::onCancelClicked,
        destructive = true,
        extra = if (model.notSaved) ({ NotSavedLine() }) else null,
    )
}

@Preview
@Composable
private fun RemoveMemberPreview() {
    AppTheme(darkTheme = false) {
        RemoveMemberDialog(PreviewRemoveMemberComponent(RemoveMemberComponent.Model(PeerName("Sam", "7C41"))))
    }
}
