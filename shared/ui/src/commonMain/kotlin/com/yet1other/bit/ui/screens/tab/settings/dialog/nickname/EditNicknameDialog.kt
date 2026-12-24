package com.yet1other.bit.ui.screens.tab.settings.dialog.nickname

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.identity.NicknameCheck
import com.yet1other.bit.feature.tab.settings.dialog.nickname.EditNicknameComponent
import com.yet1other.bit.feature.tab.settings.dialog.nickname.PreviewEditNicknameComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.action_cancel
import com.yet1other.bit.resources.action_save
import com.yet1other.bit.resources.common_not_saved
import com.yet1other.bit.resources.nickname_title
import com.yet1other.bit.resources.ob_nickname
import com.yet1other.bit.resources.settings_nickname_left
import com.yet1other.bit.resources.settings_nickname_longest
import com.yet1other.bit.ui.common.nicknameErrorText
import com.yet1other.bit.ui.screens.tab.settings.component.settingsButtonShapes
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * C10 Edit nickname (Limits.dc.html): a text field with the counter ("2 left" from 80% of the limit; at 0 also
 * "Nicknames are short. This is the longest it can be."), Save and Cancel. The error shows after Save. The counter
 * is a polite live region, so screen readers hear it when it appears and at 0. The UI never says "bytes".
 */
@Composable
internal fun EditNicknameDialog(component: EditNicknameComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    AlertDialog(
        onDismissRequest = component::onCancelClicked,
        modifier = modifier,
        title = { Text(stringResource(Res.string.nickname_title)) },
        text = {
            TextField(
                value = model.text,
                onValueChange = component::onTextChanged,
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                label = { Text(stringResource(Res.string.ob_nickname)) },
                isError = model.error != null || model.notSaved,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { component.onSaveClicked() }),
                supportingText = supportingText(model),
            )
        },
        confirmButton = {
            TextButton(onClick = component::onSaveClicked, shapes = settingsButtonShapes()) {
                Text(stringResource(Res.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = component::onCancelClicked, shapes = settingsButtonShapes()) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}

/** The error after Save (why it cannot be saved, or that it was not), else the counter near the limit, else nothing. */
private fun supportingText(model: EditNicknameComponent.Model): (@Composable () -> Unit)? {
    model.error?.let { error -> return { Text(nicknameErrorText(error)) } }
    if (model.notSaved) {
        return { Text(stringResource(Res.string.common_not_saved), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    }
    val left = model.left ?: return null
    return { NicknameCounter(left) }
}

/** "2 left" at the end; at 0 also "Nicknames are short. This is the longest it can be." A polite live region. */
@Composable
private fun NicknameCounter(left: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (left == 0) {
            Text(stringResource(Res.string.settings_nickname_longest), modifier = Modifier.weight(1f))
        } else {
            Spacer(Modifier.weight(1f))
        }
        Text(pluralStringResource(Res.plurals.settings_nickname_left, left, left))
    }
}

@Preview
@Composable
private fun EditNicknameLightPreview() {
    AppTheme(darkTheme = false) { EditNicknameDialog(PreviewEditNicknameComponent()) }
}

@Preview
@Composable
private fun EditNicknameDarkPreview() {
    AppTheme(darkTheme = true) { EditNicknameDialog(PreviewEditNicknameComponent(text = "Ruslan from camp B", left = 2)) }
}

@Preview
@Composable
private fun EditNicknameLimitPreview() {
    AppTheme(darkTheme = false) {
        EditNicknameDialog(PreviewEditNicknameComponent(text = "Ruslan from camp B, tent 14", left = 0))
    }
}

@Preview
@Composable
private fun EditNicknameErrorPreview() {
    AppTheme(darkTheme = true) { EditNicknameDialog(PreviewEditNicknameComponent(text = "C#", error = NicknameCheck.HasNumberSign)) }
}
