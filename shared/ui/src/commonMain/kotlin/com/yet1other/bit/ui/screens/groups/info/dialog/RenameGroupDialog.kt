package com.yet1other.bit.ui.screens.groups.info.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.groups.info.rename.RenameGroupComponent
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_cancel
import com.yet1other.bit.resources.groups_name_label
import com.yet1other.bit.resources.groups_name_left
import com.yet1other.bit.resources.groups_rename_help
import com.yet1other.bit.resources.groups_rename_title
import com.yet1other.bit.resources.groups_save
import com.yet1other.bit.ui.screens.groups.NotSavedLine
import org.jetbrains.compose.resources.stringResource

/** "Rename the group" (ADR-061): the field has the focus at once, and takes no more than fits the limit. */
@Composable
internal fun RenameGroupDialog(component: RenameGroupComponent) {
    val model by component.model.subscribeAsState()
    // The model has the text; here is only the cursor, which starts after the name.
    var field by remember { mutableStateOf(TextFieldValue(model.name, TextRange(model.name.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = component::onCancelClicked,
        title = { Text(stringResource(Res.string.groups_rename_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TextField(
                    value = if (field.text == model.name) field else TextFieldValue(model.name, TextRange(model.name.length)),
                    onValueChange = {
                        field = it
                        component.onNameChanged(it.text)
                    },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    label = { Text(stringResource(Res.string.groups_name_label)) },
                    supportingText = {
                        Text(model.left?.let { stringResource(Res.string.groups_name_left, it) } ?: stringResource(Res.string.groups_rename_help))
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { component.onSaveClicked() }),
                )
                if (model.notSaved) NotSavedLine()
            }
        },
        confirmButton = {
            TextButton(onClick = component::onSaveClicked, enabled = model.canSave) { Text(stringResource(Res.string.groups_save)) }
        },
        dismissButton = {
            TextButton(onClick = component::onCancelClicked) { Text(stringResource(Res.string.common_cancel)) }
        },
    )
}
