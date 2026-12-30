package com.yet1other.bit.ui.screens.tab.settings.dialog.choice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.tab.settings.dialog.choice.ChoiceComponent
import com.yet1other.bit.feature.tab.settings.dialog.choice.PreviewChoiceComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_cancel
import com.yet1other.bit.resources.common_ok
import com.yet1other.bit.ui.screens.tab.settings.component.settingsButtonShapes
import org.jetbrains.compose.resources.stringResource

/**
 * A choice dialog for one setting (ChoiceComponent): [title], an optional [description], a radio group of the options
 * (label in body-large, an optional second line), Cancel and OK. The value changes only on OK; a tap outside or Back
 * cancels. The parent's Dialog type says which setting it is, so the caller names the options.
 */
@Composable
internal fun <T : Any> ChoiceDialog(
    component: ChoiceComponent<T>,
    title: String,
    optionLabel: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    description: String? = null,
    optionDescription: (@Composable (T) -> String)? = null,
) {
    val model by component.model.subscribeAsState()

    AlertDialog(
        onDismissRequest = component::onCancelClicked,
        modifier = modifier,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (description != null) {
                    Text(description, style = MaterialTheme.typography.bodyMedium)
                }
                Column(Modifier.selectableGroup()) {
                    model.options.forEach { option ->
                        ChoiceRow(
                            selected = option == model.selected,
                            label = optionLabel(option),
                            description = optionDescription?.invoke(option),
                            onClick = { component.onOptionSelected(option) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = component::onConfirmClicked, shapes = settingsButtonShapes()) {
                Text(stringResource(Res.string.common_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = component::onCancelClicked, shapes = settingsButtonShapes()) {
                Text(stringResource(Res.string.common_cancel))
            }
        },
    )
}

/** One radio row: at least 48 dp, the whole row selects (one "radio button" node for screen readers). */
@Composable
private fun ChoiceRow(selected: Boolean, label: String, description: String?, onClick: () -> Unit) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = AppTokens.Size.touchTarget)
                .clip(MaterialTheme.shapes.small)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private enum class PreviewOption {
    First,
    Second,
    Third,
}

@Composable
private fun PreviewChoice() {
    ChoiceDialog(
        component = PreviewChoiceComponent(PreviewOption.entries, PreviewOption.Second),
        title = "Battery mode",
        description = "Preview description.",
        optionLabel = { it.name },
        optionDescription = { "About ${it.name}." },
    )
}

@Preview
@Composable
private fun ChoiceDialogLightPreview() {
    AppTheme(darkTheme = false) { PreviewChoice() }
}

@Preview
@Composable
private fun ChoiceDialogDarkPreview() {
    AppTheme(darkTheme = true) { PreviewChoice() }
}
