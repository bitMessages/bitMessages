package com.yet1other.bit.ui.screens.assistant.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.assistant.AnswerStyle
import com.yet1other.bit.domain.assistant.BuiltInModel
import com.yet1other.bit.feature.assistant.AssistantComponent.Status
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.assistant_back
import com.yet1other.bit.resources.assistant_check_again
import com.yet1other.bit.resources.assistant_checking
import com.yet1other.bit.resources.assistant_choose_model
import com.yet1other.bit.resources.assistant_menu
import com.yet1other.bit.resources.assistant_name
import com.yet1other.bit.resources.assistant_notice
import com.yet1other.bit.resources.assistant_off_body
import com.yet1other.bit.resources.assistant_off_title
import com.yet1other.bit.resources.assistant_on_this_phone
import com.yet1other.bit.resources.assistant_pill_description
import com.yet1other.bit.resources.assistant_placeholder
import com.yet1other.bit.resources.assistant_prepare_action
import com.yet1other.bit.resources.assistant_prepare_body
import com.yet1other.bit.resources.assistant_prepare_later_body
import com.yet1other.bit.resources.assistant_prepare_title
import com.yet1other.bit.resources.assistant_preparing_body
import com.yet1other.bit.resources.assistant_preparing_title
import com.yet1other.bit.resources.assistant_send
import com.yet1other.bit.resources.assistant_stop
import com.yet1other.bit.resources.assistant_style_description
import com.yet1other.bit.resources.ic_arrow_back
import com.yet1other.bit.resources.ic_auto_awesome
import com.yet1other.bit.resources.ic_download
import com.yet1other.bit.resources.ic_info
import com.yet1other.bit.resources.ic_lock
import com.yet1other.bit.resources.ic_more_vert
import com.yet1other.bit.resources.ic_send
import com.yet1other.bit.resources.ic_stop_filled
import com.yet1other.bit.resources.ic_tune
import com.yet1other.bit.resources.ic_warning
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.CircleIconButtonStyle
import com.yet1other.bit.ui.common.FloatingComposerBar
import com.yet1other.bit.ui.common.FloatingComposerField
import com.yet1other.bit.ui.common.FloatingTitlePill
import com.yet1other.bit.ui.common.FloatingTitlePillDefaults
import com.yet1other.bit.ui.common.FloatingTopBar
import com.yet1other.bit.ui.screens.assistant.label
import com.yet1other.bit.ui.screens.assistant.modelName
import com.yet1other.bit.ui.screens.assistant.texts
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The assistant's floating top bar: Back, the pill (AI avatar, "Assistant", "Gemini Nano · on this phone") that
 * opens the model sheet, and More (the chat menu).
 */
@Composable
internal fun AssistantTopBar(
    assistant: BuiltInModel?,
    showBack: Boolean,
    onBackClicked: () -> Unit,
    onModelClicked: () -> Unit,
    onMenuClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val subtitle = stringResource(Res.string.assistant_on_this_phone, modelName(assistant))
    FloatingTopBar(
        modifier = modifier,
        navigationIcon = if (showBack) {
            {
                CircleIconButton(
                    painter = painterResource(Res.drawable.ic_arrow_back),
                    contentDescription = stringResource(Res.string.assistant_back),
                    onClick = onBackClicked,
                )
            }
        } else {
            null
        },
        title = {
            FloatingTitlePill(
                title = stringResource(Res.string.assistant_name),
                modifier = Modifier.semantics { heading() },
                onClick = onModelClicked,
                onClickLabel = stringResource(Res.string.assistant_choose_model),
                contentDescription = stringResource(Res.string.assistant_pill_description, subtitle),
                avatar = { AssistantAvatar(size = AvatarSize.Small) },
                status = {
                    FloatingTitlePillDefaults.StatusIcon(painterResource(Res.drawable.ic_lock))
                    FloatingTitlePillDefaults.StatusText(subtitle)
                },
                compactStatus = { FloatingTitlePillDefaults.StatusIcon(painterResource(Res.drawable.ic_lock)) },
            )
        },
        actions = {
            CircleIconButton(
                painter = painterResource(Res.drawable.ic_more_vert),
                contentDescription = stringResource(Res.string.assistant_menu),
                onClick = onMenuClicked,
            )
        },
    )
}

/** The assistant's avatar: a primary-container circle with the sparkle. Also on Home. */
@Composable
internal fun AssistantAvatar(size: Dp, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(colors.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_auto_awesome),
            contentDescription = null,
            tint = colors.onPrimaryContainer,
            modifier = Modifier.size(if (size >= AvatarSize.Medium) AppTokens.Size.icon else AppTokens.Size.iconMedium),
        )
    }
}

/** "Runs only on this phone. Answers can be wrong.": the system line under the top bar. */
@Composable
internal fun AssistantNotice(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_lock),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.iconSmall),
        )
        Text(
            text = stringResource(Res.string.assistant_notice),
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * The composer: "Question for the assistant", the style chip ("Balanced", opens the answer settings) under the
 * field, and Send, which Stop replaces while an answer is written. Off while the model can't answer.
 */
@Composable
internal fun AssistantComposer(
    text: String,
    canSend: Boolean,
    answering: Boolean,
    enabled: Boolean,
    style: AnswerStyle,
    onTextChanged: (String) -> Unit,
    onSendClicked: () -> Unit,
    onStopClicked: () -> Unit,
    onStyleClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val placeholder = stringResource(Res.string.assistant_placeholder)
    val styleLabel = stringResource(style.label)
    val styleDescription = stringResource(Res.string.assistant_style_description, styleLabel)
    FloatingComposerBar(
        modifier = modifier,
        actions = {
            if (answering) {
                CircleIconButton(
                    painter = painterResource(Res.drawable.ic_stop_filled),
                    contentDescription = stringResource(Res.string.assistant_stop),
                    onClick = onStopClicked,
                    style = CircleIconButtonStyle.Filled,
                )
            } else {
                CircleIconButton(
                    painter = painterResource(Res.drawable.ic_send),
                    contentDescription = stringResource(Res.string.assistant_send),
                    onClick = onSendClicked,
                    enabled = canSend,
                    style = if (text.isNotBlank()) CircleIconButtonStyle.Filled else CircleIconButtonStyle.Tonal,
                )
            }
        },
    ) {
        FloatingComposerField(
            value = text,
            onValueChange = onTextChanged,
            placeholder = placeholder,
            accessibilityLabel = placeholder,
            enabled = enabled,
            bottom = {
                AssistChip(
                    onClick = onStyleClicked,
                    enabled = enabled,
                    label = { Text(styleLabel) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(Res.drawable.ic_tune),
                            contentDescription = null,
                            modifier = Modifier.size(AppTokens.Size.iconSmall),
                        )
                    },
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = styleDescription
                        role = Role.Button
                    },
                )
            },
        )
    }
}

/**
 * Assistant-states: what the screen shows while the model can't answer: checking, getting ready ("Get it ready"
 * where the system lets the app ask), not on this phone, turned off in the system, a system update or space
 * needed, or off in Settings. Read when it changes.
 */
@Composable
internal fun AssistantStatusCard(
    status: Status,
    assistant: BuiltInModel?,
    onPrepareClicked: () -> Unit,
    onCheckAgainClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (status == Status.Ready) return
    val name = modelName(assistant)
    val colors = MaterialTheme.colorScheme
    val (icon, title, body) = when (status) {
        Status.Checking -> Triple(Res.drawable.ic_auto_awesome, stringResource(Res.string.assistant_checking), null)
        is Status.Preparing -> when {
            status.inProgress -> Triple(
                Res.drawable.ic_download,
                stringResource(Res.string.assistant_preparing_title),
                stringResource(Res.string.assistant_preparing_body, name),
            )
            status.canStart -> Triple(
                Res.drawable.ic_download,
                stringResource(Res.string.assistant_prepare_title),
                stringResource(Res.string.assistant_prepare_body, name),
            )
            else -> Triple(
                Res.drawable.ic_info,
                stringResource(Res.string.assistant_prepare_title),
                stringResource(Res.string.assistant_prepare_later_body, name),
            )
        }
        is Status.Unavailable -> {
            val (titleRes, bodyRes) = status.reason.texts
            Triple(Res.drawable.ic_warning, stringResource(titleRes), stringResource(bodyRes))
        }
        Status.Off -> Triple(
            Res.drawable.ic_info,
            stringResource(Res.string.assistant_off_title),
            stringResource(Res.string.assistant_off_body),
        )
        Status.Ready -> return
    }
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(AppTokens.Size.icon),
                )
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            if (body != null) {
                Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            when {
                status is Status.Preparing && status.canStart && !status.inProgress ->
                    Button(onClick = onPrepareClicked) { Text(stringResource(Res.string.assistant_prepare_action)) }
                status is Status.Unavailable || (status is Status.Preparing && !status.canStart) ->
                    OutlinedButton(onClick = onCheckAgainClicked) { Text(stringResource(Res.string.assistant_check_again)) }
            }
        }
    }
}
