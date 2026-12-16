package com.yet1other.bit.ui.screens.assistant

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.assistant.AssistantComponent
import com.yet1other.bit.feature.assistant.AssistantComponent.Message
import com.yet1other.bit.feature.assistant.AssistantComponent.Model
import com.yet1other.bit.feature.assistant.AssistantComponent.Status
import com.yet1other.bit.feature.assistant.PreviewAssistantComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.assistant_empty_body
import com.yet1other.bit.resources.assistant_empty_title
import com.yet1other.bit.resources.ic_auto_awesome
import com.yet1other.bit.ui.common.EmptyState
import com.yet1other.bit.ui.screens.assistant.component.AssistantComposer
import com.yet1other.bit.ui.screens.assistant.component.AssistantNewChatLine
import com.yet1other.bit.ui.screens.assistant.component.AssistantNotice
import com.yet1other.bit.ui.screens.assistant.component.AssistantQuestion
import com.yet1other.bit.ui.screens.assistant.component.AssistantReply
import com.yet1other.bit.ui.screens.assistant.component.AssistantStatusCard
import com.yet1other.bit.ui.screens.assistant.component.AssistantTopBar
import com.yet1other.bit.ui.screens.assistant.component.AssistantWriting
import com.yet1other.bit.ui.screens.assistant.sheet.AssistantSheet
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The assistant's chat (ADR-051; AiChat, Assistant-states): the floating top bar, "Runs only on this phone. Answers
 * can be wrong.", the model's state while it can't answer, questions and answers (newest at the bottom, the answer
 * being written last) and the composer, where Stop replaces Send. The sheets open over it.
 * [showBack]: false when the chat is shown next to the chat list.
 */
@Composable
fun AssistantContent(component: AssistantComponent, modifier: Modifier = Modifier, showBack: Boolean = true) {
    val model by component.model.subscribeAsState()
    Box(modifier.fillMaxSize()) {
        AssistantChat(model, component, showBack)
    }
    model.sheet?.let { sheet ->
        AssistantSheet(
            sheet = sheet,
            assistant = model.assistant,
            onDismiss = component::onSheetDismissed,
            onSettingsChanged = component::onSettingsChanged,
            onSettingsReset = component::onSettingsReset,
            onSettingsDone = component::onSettingsDone,
            onToolClicked = component::onToolClicked,
            onMenuAction = component::onMenuAction,
            onClearConfirmed = component::onClearConfirmed,
        )
    }
}

@Composable
private fun AssistantChat(model: Model, component: AssistantComponent, showBack: Boolean) {
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    var topHeight by remember { mutableIntStateOf(0) }
    var bottomHeight by remember { mutableIntStateOf(0) }
    val topPadding = with(density) { topHeight.toDp() }
    val bottomPadding = with(density) { bottomHeight.toDp() }
    val reversed = remember(model.messages) { model.messages.asReversed() }
    val lastFailed = model.messages.lastOrNull()?.let { it is Message.Reply && it.error != null } == true
    val empty = model.messages.isEmpty() && model.writing == null

    // Follow the newest line and the answer as it grows.
    LaunchedEffect(model.messages.lastOrNull()?.id, model.writing != null) {
        if (!empty) listState.scrollToItem(0)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize()) {
            if (empty) {
                if (model.status == Status.Ready) {
                    EmptyState(
                        title = stringResource(Res.string.assistant_empty_title),
                        icon = painterResource(Res.drawable.ic_auto_awesome),
                        body = stringResource(Res.string.assistant_empty_body),
                        modifier = Modifier.fillMaxSize().padding(top = topPadding, bottom = bottomPadding),
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    reverseLayout = true,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding + 8.dp, bottom = bottomPadding + 8.dp),
                ) {
                    model.writing?.let { writing ->
                        item(key = "writing", contentType = "writing") { AssistantWriting(writing, model.assistant) }
                    }
                    items(reversed, key = { it.id.value }, contentType = { it::class }) { message ->
                        when (message) {
                            is Message.Question -> AssistantQuestion(message)
                            is Message.Reply -> AssistantReply(
                                message = message,
                                canRetry = lastFailed && message == model.messages.last() && !model.answering,
                                onLongPressed = component::onReplyLongPressed,
                                onRetryClicked = component::onRetryClicked,
                            )
                            is Message.NewChat -> AssistantNewChatLine()
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { topHeight = it.height },
            ) {
                AssistantTopBar(
                    assistant = model.assistant,
                    showBack = showBack,
                    onBackClicked = component::onBackClicked,
                    onModelClicked = component::onModelClicked,
                    onMenuClicked = component::onMenuClicked,
                )
                AssistantNotice()
                AssistantStatusCard(
                    status = model.status,
                    assistant = model.assistant,
                    onPrepareClicked = component::onPrepareClicked,
                    onCheckAgainClicked = component::onCheckAgainClicked,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            AssistantComposer(
                text = model.text,
                canSend = model.canSend,
                answering = model.answering,
                enabled = model.status == Status.Ready,
                style = model.style,
                onTextChanged = component::onTextChanged,
                onSendClicked = component::onSendClicked,
                onStopClicked = component::onStopClicked,
                onStyleClicked = component::onStyleClicked,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { bottomHeight = it.height },
            )
        }
    }
}

@Composable
private fun AssistantPreview(state: PreviewAssistantComponent.State, dark: Boolean) {
    AppTheme(darkTheme = dark) {
        AssistantContent(remember(state) { PreviewAssistantComponent(state) })
    }
}

@Preview
@Composable
private fun AssistantChatPreview() = AssistantPreview(PreviewAssistantComponent.State.Chat, dark = false)

@Preview
@Composable
private fun AssistantChatDarkPreview() = AssistantPreview(PreviewAssistantComponent.State.Chat, dark = true)

@Preview
@Composable
private fun AssistantWritingPreview() = AssistantPreview(PreviewAssistantComponent.State.Writing, dark = false)

@Preview
@Composable
private fun AssistantEmptyPreview() = AssistantPreview(PreviewAssistantComponent.State.Empty, dark = false)

@Preview
@Composable
private fun AssistantPreparingPreview() = AssistantPreview(PreviewAssistantComponent.State.Preparing, dark = false)

@Preview
@Composable
private fun AssistantUnavailablePreview() = AssistantPreview(PreviewAssistantComponent.State.Unavailable, dark = true)

@Preview
@Composable
private fun AssistantModelsPreview() = AssistantPreview(PreviewAssistantComponent.State.Models, dark = false)

@Preview
@Composable
private fun AssistantSettingsPreview() = AssistantPreview(PreviewAssistantComponent.State.Settings, dark = false)

@Preview
@Composable
private fun AssistantToolsPreview() = AssistantPreview(PreviewAssistantComponent.State.Tools, dark = false)

@Preview
@Composable
private fun AssistantMenuPreview() = AssistantPreview(PreviewAssistantComponent.State.Menu, dark = false)
