package com.yet1other.bit.ui.screens.chat.dialog.clear

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.yet1other.bit.feature.chat.dialog.clear.ClearHistoryComponent
import com.yet1other.bit.feature.chat.dialog.clear.PreviewClearHistoryComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.common.ConfirmDialog
import com.yet1other.bit.ui.common.peerNameText
import org.jetbrains.compose.resources.stringResource

/**
 * Clear history on this phone: "Clear history on this phone?", "Messages stay on Sam's phone. Yours that have not gone
 * yet are not sent. You cannot undo this.", Cancel and Clear in the error colour, as the delete dialog.
 */
@Composable
internal fun ClearHistoryDialog(component: ClearHistoryComponent) {
    ConfirmDialog(
        title = stringResource(Res.string.chatsheet_clear_history_title),
        text = stringResource(Res.string.chatsheet_clear_history_body, peerNameText(component.peer)),
        confirmLabel = stringResource(Res.string.chatsheet_clear_history_confirm),
        onConfirm = component::onClearClicked,
        onDismissRequest = component::onCancelClicked,
        destructive = true,
    )
}

@Preview
@Composable
private fun ClearHistoryLightPreview() {
    AppTheme(darkTheme = false) { ClearHistoryDialog(PreviewClearHistoryComponent()) }
}

@Preview
@Composable
private fun ClearHistoryDarkPreview() {
    AppTheme(darkTheme = true) { ClearHistoryDialog(PreviewClearHistoryComponent()) }
}
