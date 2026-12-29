package com.yet1other.bit.ui.screens.groups.info.dialog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.groups.info.remove.RemoveMemberComponent
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.groups_remove_body
import com.yet1other.bit.resources.groups_remove_confirm
import com.yet1other.bit.resources.groups_remove_title
import com.yet1other.bit.resources.groups_take_back_body
import com.yet1other.bit.resources.groups_take_back_confirm
import com.yet1other.bit.resources.groups_take_back_title
import com.yet1other.bit.resources.ic_person_remove
import com.yet1other.bit.ui.common.ConfirmDialog
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.groups.NotSavedLine
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** "Remove Sam?" (ADR-061), or "Take back the invitation of Sam?" while they have not answered it. */
@Composable
internal fun RemoveMemberDialog(component: RemoveMemberComponent) {
    val model by component.model.subscribeAsState()
    ConfirmDialog(
        title = stringResource(if (model.invited) Res.string.groups_take_back_title else Res.string.groups_remove_title, peerNameText(model.name)),
        text = stringResource(if (model.invited) Res.string.groups_take_back_body else Res.string.groups_remove_body),
        icon = painterResource(Res.drawable.ic_person_remove),
        confirmLabel = stringResource(if (model.invited) Res.string.groups_take_back_confirm else Res.string.groups_remove_confirm),
        onConfirm = component::onRemoveClicked,
        onDismissRequest = component::onCancelClicked,
        destructive = true,
        extra = if (model.notSaved) ({ NotSavedLine() }) else null,
    )
}
