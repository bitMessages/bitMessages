package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.PastCall
import com.yet1other.bit.feature.chat.main.ChatComponent.Item
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_line_action
import com.yet1other.bit.resources.call_line_busy
import com.yet1other.bit.resources.call_line_call_back
import com.yet1other.bit.resources.call_line_declined
import com.yet1other.bit.resources.call_line_details
import com.yet1other.bit.resources.call_line_incoming
import com.yet1other.bit.resources.call_line_lost
import com.yet1other.bit.resources.call_line_missed
import com.yet1other.bit.resources.call_line_no_answer
import com.yet1other.bit.resources.call_line_not_started
import com.yet1other.bit.resources.call_line_outgoing
import com.yet1other.bit.resources.ic_call
import com.yet1other.bit.ui.common.callLengthText
import com.yet1other.bit.ui.common.icon
import com.yet1other.bit.ui.common.iconColor
import kotlin.time.Duration
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * "Outgoing call, 14:32 · 2 min 14 s" as a bubble on the side of the one who called, or "Missed call". Not a message:
 * it has no menu, no reactions and is never selected. A tap calls them ([onClick]; null where nobody can be called).
 */
@Composable
internal fun CallRow(item: Item.Call, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val call = item.call
    val colors = MaterialTheme.colorScheme
    val title =
        stringResource(
            when {
                call.outgoing -> Res.string.call_line_outgoing
                call.missed -> Res.string.call_line_missed
                else -> Res.string.call_line_incoming
            },
        )
    val how = if (call.missed && onClick == null) null else howItWent(call)
    val details = if (how == null) item.time else stringResource(Res.string.call_line_details, item.time, how)
    val spoken = "$title. $details"
    val action = stringResource(Res.string.call_line_action)
    val content = BubbleDefaults.contentColor(call.outgoing)
    Box(modifier.fillMaxWidth(), contentAlignment = if (call.outgoing) Alignment.CenterEnd else Alignment.CenterStart) {
        Row(
            modifier =
                Modifier.widthIn(min = MinWidth, max = BubbleDefaults.MaxWidth)
                    .heightIn(min = 56.dp)
                    .clip(BubbleDefaults.shape(call.outgoing, joined = false))
                    .background(BubbleDefaults.containerColor(call.outgoing))
                    .then(
                        if (onClick == null) Modifier
                        else Modifier.clickable(onClickLabel = action, role = Role.Button, onClick = onClick),
                    )
                    .clearAndSetSemantics { contentDescription = spoken }
                    .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f, fill = false)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = content)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painterResource(call.icon),
                        contentDescription = null,
                        tint = call.iconColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        details,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (call.outgoing) content else colors.onSurfaceVariant,
                    )
                }
            }
            if (onClick != null)
                Icon(painterResource(Res.drawable.ic_call), contentDescription = null, tint = colors.primary)
        }
    }
}

/** How long they talked, else why they did not. */
@Composable
private fun howItWent(call: PastCall): String {
    if (call.talked > Duration.ZERO) return callLengthText(call.talked)
    if (call.missed) return stringResource(Res.string.call_line_call_back)
    return when (call.outcome) {
        CallOutcome.Ended -> callLengthText(call.talked)
        CallOutcome.NoAnswer -> stringResource(Res.string.call_line_no_answer)
        CallOutcome.Declined -> stringResource(Res.string.call_line_declined)
        CallOutcome.Busy -> stringResource(Res.string.call_line_busy)
        CallOutcome.Cannot -> stringResource(Res.string.call_line_not_started)
        CallOutcome.Lost -> stringResource(Res.string.call_line_lost)
    }
}

private val MinWidth = 216.dp
