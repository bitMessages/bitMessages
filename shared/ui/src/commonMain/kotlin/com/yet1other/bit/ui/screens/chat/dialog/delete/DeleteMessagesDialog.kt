package com.yet1other.bit.ui.screens.chat.dialog.delete

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.dialog.delete.DeleteMessagesComponent
import com.yet1other.bit.feature.chat.dialog.delete.PreviewDeleteMessagesComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chatsheet_delete_alone_body
import com.yet1other.bit.resources.groups_delete_many_body
import com.yet1other.bit.resources.groups_delete_one_body
import com.yet1other.bit.ui.common.ConfirmDialog
import com.yet1other.bit.ui.common.peerNameText
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Delete (Chat.dc.html "delete-confirm"): "Delete this message on this phone?" or "Delete 2 messages on this phone?",
 * "It stays on Sam's phone. You cannot undo this.", Cancel and Delete in the error colour. When every message is yours,
 * an "Also delete for Sam" checkbox; ticked, the title says "for everyone" and the text that it also goes from Sam's
 * phone once that phone is in range.
 */
@Composable
internal fun DeleteMessagesDialog(component: DeleteMessagesComponent) {
    val model by component.model.subscribeAsState()
    val peer = model.peer?.let { peerNameText(it) }
    val one = model.count <= 1
    val everyone = model.forEveryone
    ConfirmDialog(
        title =
            when {
                everyone && one -> stringResource(Res.string.chatsheet_delete_everyone_one_title)
                everyone ->
                    pluralStringResource(Res.plurals.chatsheet_delete_everyone_many_title, model.count, model.count)
                one -> stringResource(Res.string.chatsheet_delete_one_title)
                else -> pluralStringResource(Res.plurals.chatsheet_delete_many_title, model.count, model.count)
            },
        text =
            if (peer == null)
                stringResource(
                    when {
                        !model.inGroup -> Res.string.chatsheet_delete_alone_body
                        one -> Res.string.groups_delete_one_body
                        else -> Res.string.groups_delete_many_body
                    },
                )
            else
                stringResource(
                    when {
                        everyone && one -> Res.string.chatsheet_delete_everyone_one_body
                        everyone -> Res.string.chatsheet_delete_everyone_many_body
                        one -> Res.string.chatsheet_delete_one_body
                        else -> Res.string.chatsheet_delete_many_body
                    },
                    peer,
                ),
        confirmLabel = stringResource(Res.string.chatsheet_delete_confirm),
        onConfirm = component::onDeleteClicked,
        onDismissRequest = component::onCancelClicked,
        destructive = true,
        extra =
            if (model.forEveryoneOffered && peer != null) {
                { ForEveryoneOption(peer, checked = everyone, onToggle = component::onForEveryoneToggled) }
            } else {
                null
            },
    )
}

/** The whole row toggles the box, so its label is the touch target too. */
@Composable
private fun ForEveryoneOption(peer: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(top = AppTokens.Spacing.space150)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() }),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(
            text = stringResource(Res.string.chatsheet_delete_everyone_option, peer),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = AppTokens.Spacing.space150),
        )
    }
}

@Preview
@Composable
private fun DeleteMessagesLightPreview() {
    AppTheme(darkTheme = false) { DeleteMessagesDialog(PreviewDeleteMessagesComponent(count = 1)) }
}

@Preview
@Composable
private fun DeleteMessagesDarkPreview() {
    AppTheme(darkTheme = true) { DeleteMessagesDialog(PreviewDeleteMessagesComponent(count = 2)) }
}

@Preview
@Composable
private fun DeleteForEveryonePreview() {
    AppTheme(darkTheme = false) { DeleteMessagesDialog(PreviewDeleteMessagesComponent(count = 1, forEveryone = true)) }
}
