package com.yet1other.bit.ui.screens.chat.sheet.info

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.chat.MessageStatus
import com.yet1other.bit.feature.chat.main.ChatComponent.Transport
import com.yet1other.bit.feature.chat.sheet.info.MessageInfoComponent
import com.yet1other.bit.feature.chat.sheet.info.MessageInfoComponent.Path
import com.yet1other.bit.feature.chat.sheet.info.MessageInfoComponent.StepKind
import com.yet1other.bit.feature.chat.sheet.info.PreviewMessageInfoComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.groups_receipts_delivered
import com.yet1other.bit.resources.groups_receipts_missing
import com.yet1other.bit.resources.groups_receipts_note
import com.yet1other.bit.ui.common.AppModalBottomSheet
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.PeerNameLine
import com.yet1other.bit.ui.common.VerifiedIcon
import com.yet1other.bit.ui.common.peerNameSpoken
import com.yet1other.bit.ui.screens.chat.sheet.SheetQuote
import com.yet1other.bit.ui.screens.chat.sheet.sheetMoment
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Message info (Chat.dc.html "msg-info"): "Message info", the quoted message, then one row per step with its time
 * (check Sent, done_all Delivered, visibility Read), Transport and Path. Without step times the sheet shows one row for
 * the status, or "Received" for the peer's message, at [MessageInfoComponent.Model.at]. An edited text adds "Edited"
 * with its time and, until the peer's phone has it, a line that says so.
 */
@Composable
internal fun MessageInfoSheet(component: MessageInfoComponent) {
    val model by component.model.subscribeAsState()
    AppModalBottomSheet(onDismissRequest = component::onDismissed) {
        MessageInfoBody(model)
    }
}

@Composable
internal fun MessageInfoBody(model: MessageInfoComponent.Model) {
    // Those who do not have it come first.
    val (delivered, missing) = model.receipts.partition { it.delivered }
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "message") {
            Column { MessageSteps(model) }
        }
        receipts(Res.string.groups_receipts_missing, missing)
        receipts(Res.string.groups_receipts_delivered, delivered)
        if (model.receipts.isNotEmpty()) {
            item(key = "note") {
                Text(
                    text = stringResource(Res.string.groups_receipts_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
        }
    }
}

private fun LazyListScope.receipts(title: StringResource, people: List<MessageInfoComponent.Receipt>) {
    if (people.isEmpty()) return
    item(key = title.key) { ReceiptsHeader(stringResource(title), people.size) }
    items(people, key = { it.id.value }) { ReceiptRow(it) }
}

@Composable
private fun MessageSteps(model: MessageInfoComponent.Model) {
    Text(
        text = stringResource(Res.string.chatsheet_info_title),
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 4.dp).semantics { heading() },
    )
    model.body?.let { SheetQuote(it, showIcon = false, maxLines = 3) }
    if (model.steps.isNotEmpty()) {
        model.steps.forEach { step ->
            InfoRow(icon = step.kind.icon, label = stringResource(step.kind.label), value = sheetMoment(step.at))
        }
    } else {
        val single = singleRow(model.mine, model.status)
        if (single != null) {
            InfoRow(
                icon = single.first,
                label = stringResource(single.second),
                value = model.at?.let { sheetMoment(it) },
            )
        }
    }
    model.editedAt?.let {
        InfoRow(
            icon = Res.drawable.ic_edit,
            label = stringResource(Res.string.chatsheet_info_edited),
            value = sheetMoment(it),
        )
    }
    if (model.editWaiting) {
        InfoRow(
            icon = Res.drawable.ic_schedule,
            label = stringResource(Res.string.chatsheet_info_edit_waiting),
            value = null,
        )
    }
    model.transport?.let { transport ->
        InfoRow(
            icon = if (transport == Transport.Bluetooth) Res.drawable.ic_bluetooth else Res.drawable.ic_wifi_tethering,
            label = stringResource(Res.string.chatsheet_info_transport),
            value =
                stringResource(
                    if (transport == Transport.Bluetooth) Res.string.transport_ble
                    else Res.string.chatsheet_info_fast_transfer,
                ),
        )
    }
    model.path?.let { path ->
        InfoRow(
            icon = Res.drawable.ic_route,
            label = stringResource(Res.string.chatsheet_info_path),
            value =
                when (path) {
                    Path.Direct -> stringResource(Res.string.chatsheet_info_path_direct)
                    is Path.ViaHops -> pluralStringResource(Res.plurals.chatsheet_info_path_hops, path.hops, path.hops)
                },
        )
    }
}

@Composable
private fun ReceiptsHeader(text: String, count: Int) {
    Text(
        text = "$text · $count",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

@Composable
private fun ReceiptRow(receipt: MessageInfoComponent.Receipt) {
    val label = peerNameSpoken(receipt.name, receipt.verified)
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 48.dp)
                .clearAndSetSemantics { contentDescription = label }
                .padding(horizontal = 24.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PeerAvatar(receipt.avatar, receipt.name.initial, AvatarSize.Small)
        PeerNameLine(receipt.name, MaterialTheme.typography.bodyLarge, Modifier.weight(1f, fill = false))
        if (receipt.verified) VerifiedIcon()
    }
}

/** One row: 24 dp icon, label, value at the end; one node for screen readers ("Sent, Today 14:03"). */
@Composable
private fun InfoRow(icon: DrawableResource, label: String, value: String?) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 56.dp)
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.icon),
        )
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

private val StepKind.icon: DrawableResource
    get() =
        when (this) {
            StepKind.Sent -> Res.drawable.ic_check
            StepKind.Delivered -> Res.drawable.ic_done_all
            StepKind.Read -> Res.drawable.ic_visibility
        }

private val StepKind.label
    get() =
        when (this) {
            StepKind.Sent -> Res.string.status_sent
            StepKind.Delivered -> Res.string.status_delivered
            StepKind.Read -> Res.string.chatsheet_info_read
        }

/** The one row without step times: the status of an own message, or "Received". Null: nothing known yet. */
private fun singleRow(mine: Boolean, status: MessageStatus?) =
    when {
        !mine -> Res.drawable.ic_call_received to Res.string.chatsheet_info_received
        status == null -> null
        else ->
            when (status) {
                MessageStatus.Queued -> Res.drawable.ic_status_queued to Res.string.status_queued
                MessageStatus.Sending -> Res.drawable.ic_schedule to Res.string.status_sending
                MessageStatus.Sent -> Res.drawable.ic_check to Res.string.status_sent
                MessageStatus.Delivered -> Res.drawable.ic_done_all to Res.string.status_delivered
                MessageStatus.Read -> Res.drawable.ic_visibility to Res.string.chatsheet_info_read
                MessageStatus.Failed -> Res.drawable.ic_error to Res.string.chatsheet_info_failed
            }
    }

/** The sheet's content on its container, since a modal sheet does not render in a static preview. */
@Composable
private fun MessageInfoPreviewFrame(dark: Boolean, model: MessageInfoComponent.Model) {
    AppTheme(darkTheme = dark) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(top = 28.dp)) { MessageInfoBody(model) }
        }
    }
}

@Preview
@Composable
private fun MessageInfoLightPreview() =
    MessageInfoPreviewFrame(dark = false, model = PreviewMessageInfoComponent.SAMPLE)

@Preview
@Composable
private fun MessageInfoDarkPreview() =
    MessageInfoPreviewFrame(
        dark = true,
        model =
            PreviewMessageInfoComponent.SAMPLE.copy(steps = emptyList(), status = MessageStatus.Queued, path = null),
    )

/** The live sheet with [PreviewMessageInfoComponent], for interactive preview. */
@Preview
@Composable
private fun MessageInfoSheetPreview() {
    AppTheme { MessageInfoSheet(PreviewMessageInfoComponent()) }
}
