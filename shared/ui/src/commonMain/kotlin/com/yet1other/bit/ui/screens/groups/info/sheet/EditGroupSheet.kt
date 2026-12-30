package com.yet1other.bit.ui.screens.groups.info.sheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent.Hint
import com.yet1other.bit.feature.groups.info.edit.EditGroupComponent.Step
import com.yet1other.bit.feature.groups.info.edit.PreviewEditGroupComponent
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.avatar_close_label
import com.yet1other.bit.resources.groups_edit_help
import com.yet1other.bit.resources.groups_edit_title
import com.yet1other.bit.resources.groups_name_longest
import com.yet1other.bit.resources.groups_name_missing
import com.yet1other.bit.resources.groups_save
import com.yet1other.bit.ui.common.SheetHead
import com.yet1other.bit.ui.common.SheetStepBack
import com.yet1other.bit.ui.common.SheetSteps
import com.yet1other.bit.ui.screens.avatar.AvatarPickerStep
import com.yet1other.bit.ui.screens.groups.GroupSheetPreview
import com.yet1other.bit.ui.screens.groups.NotSavedLine
import com.yet1other.bit.ui.screens.groups.name.GroupAvatarEdit
import com.yet1other.bit.ui.screens.groups.name.GroupNameField
import org.jetbrains.compose.resources.stringResource

/** "Edit group" (GroupInfo7 board) and its avatar one step further. Both fill the sheet, so it keeps its height. */
@Composable
internal fun EditGroupBody(component: EditGroupComponent, modifier: Modifier = Modifier) {
    val stack by component.stack.subscribeAsState()
    SheetStepBack(enabled = stack.backStack.isNotEmpty(), onBack = component::onBackClicked)
    SheetSteps(component.stack, modifier.fillMaxSize()) { step ->
        when (step) {
            Step.Form -> Form(component)
            is Step.Avatar -> AvatarPickerStep(step.component)
        }
    }
}

@Composable
private fun Form(component: EditGroupComponent) {
    val model by component.model.subscribeAsState()
    val title = stringResource(Res.string.groups_edit_title)
    Column(Modifier.fillMaxSize().semantics { paneTitle = title }) {
        SheetHead(
            title = title,
            buttonLabel = stringResource(Res.string.avatar_close_label),
            onButtonClick = component::onCloseClicked,
            end = {
                TextButton(component::onSaveClicked, ButtonDefaults.shapes()) {
                    Text(stringResource(Res.string.groups_save))
                }
            },
        )
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            GroupAvatarEdit(
                model.name,
                model.avatar,
                component::onAvatarClicked,
                Modifier.align(Alignment.CenterHorizontally),
            )
            GroupNameField(
                name = model.name,
                onNameChange = component::onNameChanged,
                help =
                    stringResource(
                        when (model.hint) {
                            Hint.Usual -> Res.string.groups_edit_help
                            Hint.Missing -> Res.string.groups_name_missing
                            Hint.Longest -> Res.string.groups_name_longest
                        },
                    ),
                isError = model.hint == Hint.Missing,
            )
            if (model.notSaved) NotSavedLine()
        }
    }
}

@Preview @Composable private fun EditGroupPreview() = GroupSheetPreview { EditGroupBody(PreviewEditGroupComponent()) }

@Preview
@Composable
private fun EditGroupNotSavedDarkPreview() =
    GroupSheetPreview(dark = true) {
        EditGroupBody(
            PreviewEditGroupComponent(
                EditGroupComponent.Model("", Avatar.Letter(color = 9), Hint.Missing, notSaved = true),
            ),
        )
    }

@Preview(fontScale = 2f)
@Composable
private fun EditGroupLargeTextPreview() = GroupSheetPreview { EditGroupBody(PreviewEditGroupComponent()) }
