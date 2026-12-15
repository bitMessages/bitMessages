package com.yet1other.bit.ui.screens.assistant.sheet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.assistant.AnswerLength
import com.yet1other.bit.domain.assistant.AnswerSettings
import com.yet1other.bit.domain.assistant.AnswerStyle
import com.yet1other.bit.domain.assistant.BuiltInModel
import com.yet1other.bit.domain.assistant.ReplyTool
import com.yet1other.bit.feature.assistant.AssistantComponent.MenuAction
import com.yet1other.bit.feature.assistant.AssistantComponent.Sheet
import com.yet1other.bit.feature.assistant.AssistantComponent.Status
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.assistant_clear_body
import com.yet1other.bit.resources.assistant_clear_confirm
import com.yet1other.bit.resources.assistant_clear_title
import com.yet1other.bit.resources.assistant_menu_clear
import com.yet1other.bit.resources.assistant_menu_new_chat
import com.yet1other.bit.resources.assistant_menu_settings
import com.yet1other.bit.resources.assistant_models_body
import com.yet1other.bit.resources.assistant_models_built_in
import com.yet1other.bit.resources.assistant_models_checking
import com.yet1other.bit.resources.assistant_models_download
import com.yet1other.bit.resources.assistant_models_later_body
import com.yet1other.bit.resources.assistant_models_not_yet
import com.yet1other.bit.resources.assistant_models_preparing
import com.yet1other.bit.resources.assistant_models_ready
import com.yet1other.bit.resources.assistant_models_selected
import com.yet1other.bit.resources.assistant_models_title
import com.yet1other.bit.resources.assistant_models_unavailable
import com.yet1other.bit.resources.assistant_settings_advanced
import com.yet1other.bit.resources.assistant_settings_body
import com.yet1other.bit.resources.assistant_settings_default
import com.yet1other.bit.resources.assistant_settings_done
import com.yet1other.bit.resources.assistant_settings_greedy
import com.yet1other.bit.resources.assistant_settings_greedy_body
import com.yet1other.bit.resources.assistant_settings_length
import com.yet1other.bit.resources.assistant_settings_no_thinking
import com.yet1other.bit.resources.assistant_settings_reset
import com.yet1other.bit.resources.assistant_settings_style
import com.yet1other.bit.resources.assistant_settings_temperature
import com.yet1other.bit.resources.assistant_settings_temperature_body
import com.yet1other.bit.resources.assistant_settings_title
import com.yet1other.bit.resources.assistant_settings_top_k
import com.yet1other.bit.resources.assistant_settings_top_k_body
import com.yet1other.bit.resources.assistant_tool_check_spelling
import com.yet1other.bit.resources.assistant_tool_copy
import com.yet1other.bit.resources.assistant_tool_friendlier
import com.yet1other.bit.resources.assistant_tool_make_shorter
import com.yet1other.bit.resources.assistant_tool_more_formal
import com.yet1other.bit.resources.assistant_tool_rewrite
import com.yet1other.bit.resources.assistant_tool_simpler
import com.yet1other.bit.resources.assistant_tool_summarise
import com.yet1other.bit.resources.assistant_tool_translate
import com.yet1other.bit.resources.assistant_tools_footer
import com.yet1other.bit.resources.assistant_reply_actions
import com.yet1other.bit.resources.ic_auto_awesome
import com.yet1other.bit.resources.ic_check
import com.yet1other.bit.resources.ic_content_copy
import com.yet1other.bit.resources.ic_delete_sweep
import com.yet1other.bit.resources.ic_download
import com.yet1other.bit.resources.ic_edit
import com.yet1other.bit.resources.ic_chat_bubble
import com.yet1other.bit.resources.ic_tune
import com.yet1other.bit.ui.common.AppModalBottomSheet
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.ConfirmDialog
import com.yet1other.bit.ui.common.GroupedListItem
import com.yet1other.bit.ui.common.GroupedListSection
import com.yet1other.bit.ui.common.GroupedSwitchListItem
import com.yet1other.bit.ui.screens.assistant.component.AssistantAvatar
import com.yet1other.bit.ui.screens.assistant.label
import com.yet1other.bit.ui.screens.assistant.modelName
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The sheet in [sheet], over the assistant's chat. */
@Composable
internal fun AssistantSheet(
    sheet: Sheet,
    assistant: BuiltInModel?,
    onDismiss: () -> Unit,
    onSettingsChanged: (AnswerSettings) -> Unit,
    onSettingsReset: () -> Unit,
    onSettingsDone: () -> Unit,
    onToolClicked: (ReplyTool) -> Unit,
    onMenuAction: (MenuAction) -> Unit,
    onClearConfirmed: () -> Unit,
) {
    when (sheet) {
        is Sheet.Models -> ModelsSheet(sheet, onDismiss)
        is Sheet.Settings -> SettingsSheet(sheet, onSettingsChanged, onSettingsReset, onSettingsDone, onDismiss)
        is Sheet.Tools -> ToolsSheet(sheet, assistant, onToolClicked, onDismiss)
        Sheet.Menu -> MenuSheet(onMenuAction, onDismiss)
        Sheet.ConfirmClear -> ConfirmDialog(
            title = stringResource(Res.string.assistant_clear_title),
            text = stringResource(Res.string.assistant_clear_body),
            confirmLabel = stringResource(Res.string.assistant_clear_confirm),
            onConfirm = onClearConfirmed,
            onDismissRequest = onDismiss,
            destructive = true,
        )
    }
}

@Composable
private fun SheetTitle(title: String, body: String?) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        if (body != null) {
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RowIcon(icon: DrawableResource) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(AppTokens.Size.icon))
}

/**
 * C14 model sheet: "All run only on this phone. Switching keeps this chat." The phone's built-in model, selected,
 * with whether it is ready; then the design's downloadable models, each "Not available yet" (no download in v1).
 */
@Composable
private fun ModelsSheet(sheet: Sheet.Models, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    AppModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            SheetTitle(stringResource(Res.string.assistant_models_title), stringResource(Res.string.assistant_models_body))
            GroupedListSection(
                modifier = Modifier.padding(horizontal = 16.dp),
                header = stringResource(Res.string.assistant_models_built_in),
            ) {
                val state = stringResource(
                    when (sheet.status) {
                        Status.Ready -> Res.string.assistant_models_ready
                        Status.Checking -> Res.string.assistant_models_checking
                        is Status.Preparing -> Res.string.assistant_models_preparing
                        is Status.Unavailable, Status.Off -> Res.string.assistant_models_unavailable
                    },
                )
                val selected = stringResource(Res.string.assistant_models_selected)
                GroupedListItem(
                    index = 0,
                    count = 1,
                    onClick = null,
                    modifier = Modifier.semantics { stateDescription = selected },
                    leadingContent = { AssistantAvatar(size = AvatarSize.Medium) },
                    supportingContent = { Text(state) },
                    trailingContent = if (sheet.current != null) {
                        { Icon(painterResource(Res.drawable.ic_check), contentDescription = null, tint = colors.primary) }
                    } else {
                        null
                    },
                ) { Text(modelName(sheet.current)) }
            }
            GroupedListSection(
                modifier = Modifier.padding(horizontal = 16.dp),
                header = stringResource(Res.string.assistant_models_download),
            ) {
                val notYet = stringResource(Res.string.assistant_models_not_yet)
                sheet.later.forEachIndexed { index, later ->
                    GroupedListItem(
                        index = index,
                        count = sheet.later.size,
                        onClick = null,
                        enabled = false,
                        leadingContent = { RowIcon(Res.drawable.ic_download) },
                        supportingContent = { Text(later.abilities) },
                        trailingContent = { Text(notYet, style = MaterialTheme.typography.labelMedium) },
                    ) { Text(later.name) }
                }
            }
            Text(
                text = stringResource(Res.string.assistant_models_later_body),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        }
    }
}

/**
 * C15 answer settings: "For Gemini Nano. New answers use them." Style, answer length and, under Advanced, only
 * what the model has: temperature, top-k (Gemini Nano), "Always pick the likeliest words" (Apple). Neither built-in
 * model thinks, so there is no thinking switch, only a line saying so. Reset and Done; a swipe away drops the edits.
 */
@Composable
private fun SettingsSheet(
    sheet: Sheet.Settings,
    onChanged: (AnswerSettings) -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
) {
    val settings = sheet.settings
    val colors = MaterialTheme.colorScheme
    val default = stringResource(Res.string.assistant_settings_default)
    AppModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SheetTitle(
                stringResource(Res.string.assistant_settings_title),
                stringResource(Res.string.assistant_settings_body, modelName(sheet.assistant)),
            )
            SettingLabel(stringResource(Res.string.assistant_settings_style))
            Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnswerStyle.entries.forEach { style ->
                    FilterChip(
                        selected = settings.style == style,
                        onClick = { onChanged(settings.copy(style = style, temperature = null)) },
                        label = { Text(stringResource(style.label)) },
                    )
                }
            }
            SettingLabel(stringResource(Res.string.assistant_settings_length))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                AnswerLength.entries.forEachIndexed { index, length ->
                    SegmentedButton(
                        selected = settings.length == length,
                        onClick = { onChanged(settings.copy(length = length)) },
                        shape = SegmentedButtonDefaults.itemShape(index, AnswerLength.entries.size),
                    ) { Text(stringResource(length.label)) }
                }
            }
            val controls = sheet.controls
            if (controls.temperature || controls.topK || controls.greedy) {
                SettingLabel(stringResource(Res.string.assistant_settings_advanced))
            }
            if (controls.temperature) {
                val shown = settings.temperature ?: styleTemperature(settings.style)
                SliderSetting(
                    title = stringResource(Res.string.assistant_settings_temperature),
                    value = if (settings.temperature == null && shown == null) default else formatTemperature(shown ?: 1f),
                    body = stringResource(Res.string.assistant_settings_temperature_body),
                    position = shown ?: 1f,
                    range = AnswerSettings.MIN_TEMPERATURE..AnswerSettings.MAX_TEMPERATURE,
                    steps = 19,
                    enabled = !settings.greedy,
                    onChange = { onChanged(settings.copy(temperature = (it * 10).roundToInt() / 10f)) },
                )
            }
            if (controls.topK) {
                SliderSetting(
                    title = stringResource(Res.string.assistant_settings_top_k),
                    value = settings.topK?.toString() ?: default,
                    body = stringResource(Res.string.assistant_settings_top_k_body),
                    position = (settings.topK ?: DEFAULT_TOP_K_POSITION).toFloat(),
                    range = AnswerSettings.MIN_TOP_K.toFloat()..AnswerSettings.MAX_TOP_K.toFloat(),
                    steps = 0,
                    enabled = true,
                    onChange = { onChanged(settings.copy(topK = it.roundToInt())) },
                )
            }
            if (controls.greedy) {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    GroupedSwitchListItem(
                        index = 0,
                        count = 1,
                        checked = settings.greedy,
                        onCheckedChange = { onChanged(settings.copy(greedy = it)) },
                        supportingContent = { Text(stringResource(Res.string.assistant_settings_greedy_body)) },
                    ) { Text(stringResource(Res.string.assistant_settings_greedy)) }
                }
            }
            Text(
                text = stringResource(Res.string.assistant_settings_no_thinking),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onReset) { Text(stringResource(Res.string.assistant_settings_reset)) }
                Button(onClick = onDone) { Text(stringResource(Res.string.assistant_settings_done)) }
            }
        }
    }
}

@Composable
private fun SettingLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp).semantics { heading() },
    )
}

@Composable
private fun SliderSetting(
    title: String,
    value: String,
    body: String,
    position: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    enabled: Boolean,
    onChange: (Float) -> Unit,
) {
    Column(Modifier.padding(horizontal = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = position.coerceIn(range),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            enabled = enabled,
            modifier = Modifier.semantics { stateDescription = value },
        )
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** C15 Style: Precise 0.2, Creative 1.2; Balanced is the model's own default (null). */
private fun styleTemperature(style: AnswerStyle): Float? = when (style) {
    AnswerStyle.Precise -> 0.2f
    AnswerStyle.Balanced -> null
    AnswerStyle.Creative -> 1.2f
}

private fun formatTemperature(value: Float): String {
    val tenths = (value * 10).roundToInt()
    return "${tenths / 10}.${tenths % 10}"
}

/** Where the top-k slider rests while the model's default is used. */
private const val DEFAULT_TOP_K_POSITION = 40

/**
 * C19 "Do more with this message" on a reply: Summarise, Make shorter, Translate to the phone's language, Check
 * spelling and grammar, Rewrite (Friendlier, More formal, Simpler) and Copy. Each tool's answer is a new reply.
 * Footer: "Runs on this phone with Gemini Nano. Nothing is sent."
 */
@Composable
private fun ToolsSheet(sheet: Sheet.Tools, assistant: BuiltInModel?, onTool: (ReplyTool) -> Unit, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val main = listOf(
        ToolRow(ReplyTool.Summarise, Res.string.assistant_tool_summarise),
        ToolRow(ReplyTool.MakeShorter, Res.string.assistant_tool_make_shorter),
        ToolRow(ReplyTool.Translate, Res.string.assistant_tool_translate),
        ToolRow(ReplyTool.CheckSpelling, Res.string.assistant_tool_check_spelling),
    )
    val rewrite = listOf(
        ToolRow(ReplyTool.RewriteFriendlier, Res.string.assistant_tool_friendlier),
        ToolRow(ReplyTool.RewriteMoreFormal, Res.string.assistant_tool_more_formal),
        ToolRow(ReplyTool.RewriteSimpler, Res.string.assistant_tool_simpler),
    )
    AppModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            SheetTitle(stringResource(Res.string.assistant_reply_actions), null)
            GroupedListSection(Modifier.padding(horizontal = 16.dp)) {
                main.forEachIndexed { index, row ->
                    GroupedListItem(
                        index = index,
                        count = main.size + 1,
                        onClick = { onTool(row.tool) },
                        leadingContent = { RowIcon(Res.drawable.ic_auto_awesome) },
                    ) {
                        Text(
                            if (row.tool == ReplyTool.Translate) {
                                stringResource(row.label, sheet.language)
                            } else {
                                stringResource(row.label)
                            },
                        )
                    }
                }
                GroupedListItem(
                    index = main.size,
                    count = main.size + 1,
                    onClick = {
                        clipboard.setText(AnnotatedString(sheet.text))
                        onDismiss()
                    },
                    leadingContent = { RowIcon(Res.drawable.ic_content_copy) },
                ) { Text(stringResource(Res.string.assistant_tool_copy)) }
            }
            GroupedListSection(Modifier.padding(horizontal = 16.dp), header = stringResource(Res.string.assistant_tool_rewrite)) {
                rewrite.forEachIndexed { index, row ->
                    GroupedListItem(
                        index = index,
                        count = rewrite.size,
                        onClick = { onTool(row.tool) },
                        leadingContent = { RowIcon(Res.drawable.ic_edit) },
                    ) { Text(stringResource(row.label)) }
                }
            }
            Text(
                text = stringResource(Res.string.assistant_tools_footer, modelName(assistant)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        }
    }
}

private class ToolRow(val tool: ReplyTool, val label: StringResource)

/** The chat menu: Answer settings, New chat, Clear this chat. */
@Composable
private fun MenuSheet(onAction: (MenuAction) -> Unit, onDismiss: () -> Unit) {
    val rows = listOf(
        Triple(MenuAction.AnswerSettings, Res.string.assistant_menu_settings, Res.drawable.ic_tune),
        Triple(MenuAction.NewChat, Res.string.assistant_menu_new_chat, Res.drawable.ic_chat_bubble),
        Triple(MenuAction.Clear, Res.string.assistant_menu_clear, Res.drawable.ic_delete_sweep),
    )
    AppModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            GroupedListSection {
                rows.forEachIndexed { index, (action, label, icon) ->
                    GroupedListItem(
                        index = index,
                        count = rows.size,
                        onClick = { onAction(action) },
                        leadingContent = { RowIcon(icon) },
                    ) { Text(stringResource(label)) }
                }
            }
        }
    }
}
