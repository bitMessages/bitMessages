package com.yet1other.bit.ui.screens.chat.sheet.text

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.SelectionState
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.sheet.text.PreviewSelectTextComponent
import com.yet1other.bit.feature.chat.sheet.text.SelectTextComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_action_select_text
import com.yet1other.bit.ui.common.AppModalBottomSheet
import org.jetbrains.compose.resources.stringResource

/**
 * A message's text to select a part of. In the chat itself a long press selects the message, so the text has its own
 * place.
 */
@Composable
internal fun SelectTextSheet(component: SelectTextComponent) {
    AppModalBottomSheet(onDismissRequest = component::onDismissed) { SelectTextBody(component) }
}

@Composable
internal fun SelectTextBody(component: SelectTextComponent, selection: SelectionState = rememberSelectionState()) {
    val model by component.model.subscribeAsState()
    Column(
        Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
    ) {
        Text(
            stringResource(Res.string.chat_action_select_text),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(bottom = 16.dp).semantics { heading() },
        )
        SelectionContainer(selection) { Text(model.text, style = MaterialTheme.typography.bodyLarge) }
    }
}

@Preview @Composable private fun SelectTextPreview() = AppTheme { SelectTextBody(PreviewSelectTextComponent()) }
