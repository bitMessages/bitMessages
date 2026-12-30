package com.yet1other.bit.ui.screens.chat.sendfile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.sendfile.PreviewSendFileComponent
import com.yet1other.bit.feature.chat.sendfile.SendFileComponent
import com.yet1other.bit.feature.chat.sendfile.SendFileComponent.File
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.CircleIconButtonStyle
import com.yet1other.bit.ui.common.FloatingComposerBar
import com.yet1other.bit.ui.common.FloatingComposerField
import com.yet1other.bit.ui.common.FloatingTopBar
import com.yet1other.bit.ui.screens.chat.component.ByteCounter
import com.yet1other.bit.ui.screens.chat.component.PageNote
import com.yet1other.bit.ui.screens.chat.component.bytesText
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The picked file before it is sent: its name and size, and that it goes as it is. The caption and Send are where the
 * chat has them; a file that cannot be sent has neither, only what is wrong with it.
 */
@Composable
internal fun SendFileContent(component: SendFileComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize()) {
            FloatingTopBar(
                navigationIcon = {
                    CircleIconButton(
                        painter = painterResource(Res.drawable.ic_close),
                        contentDescription = stringResource(Res.string.common_close),
                        onClick = component::onCloseClicked,
                        enabled = !model.sending,
                    )
                },
                title = {
                    Text(
                        text = stringResource(Res.string.chat_kind_file),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(start = 8.dp).semantics { heading() },
                    )
                },
            )
            Box(
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier =
                        Modifier.widthIn(max = 480.dp)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    when (val file = model.file) {
                        File.Reading -> {
                            val label = stringResource(Res.string.file_reading)
                            CircularProgressIndicator(
                                Modifier.size(AppTokens.Size.iconLarge).semantics { contentDescription = label },
                            )
                        }
                        is File.Ready -> ReadyFile(file)
                        File.TooLarge -> Problem(stringResource(Res.string.file_too_large))
                        File.Unreadable -> Problem(stringResource(Res.string.file_unreadable))
                    }
                }
            }
            if (model.sending) PageNote(stringResource(Res.string.status_sending), error = false)
            if (model.notSent) PageNote(stringResource(Res.string.photos_not_sent), error = true)
            if (model.file is File.TooLarge || model.file is File.Unreadable) return@Column
            FloatingComposerBar(
                actions = {
                    CircleIconButton(
                        painter = painterResource(Res.drawable.ic_send),
                        contentDescription = stringResource(Res.string.file_send),
                        onClick = component::onSendClicked,
                        enabled = model.canSend,
                        style = CircleIconButtonStyle.Filled,
                    )
                },
                field = {
                    FloatingComposerField(
                        value = model.caption,
                        onValueChange = component::onCaptionChanged,
                        placeholder = stringResource(Res.string.photos_caption),
                        accessibilityLabel = stringResource(Res.string.photos_caption),
                        bottom =
                            model.counter?.let { counter ->
                                { ByteCounter(counter, tooLong = stringResource(Res.string.photos_caption_too_long)) }
                            },
                    )
                },
            )
        }
    }
}

@Composable
private fun ReadyFile(file: File.Ready) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(88.dp).background(colors.secondaryContainer, RoundedCornerShape(AppTokens.Corner.large)),
        Alignment.Center,
    ) {
        Icon(
            painterResource(Res.drawable.ic_description_filled),
            contentDescription = null,
            tint = colors.onSecondaryContainer,
            modifier = Modifier.size(40.dp),
        )
    }
    Column(
        Modifier.semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            file.name,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        Text(bytesText(file.bytes), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
    }
    Surface(shape = RoundedCornerShape(AppTokens.Corner.large), color = colors.surfaceContainerHigh) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                painterResource(Res.drawable.ic_info),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
            Text(stringResource(Res.string.chatsheet_attach_files_note), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Problem(text: String) {
    Icon(
        painterResource(Res.drawable.ic_error),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.error,
        modifier = Modifier.size(40.dp),
    )
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Preview
@Composable
private fun SendFilePreview() = AppTheme(darkTheme = false) { SendFileContent(PreviewSendFileComponent()) }

@Preview
@Composable
private fun SendFileTooLargePreview() =
    AppTheme(darkTheme = true) { SendFileContent(PreviewSendFileComponent(File.TooLarge)) }
