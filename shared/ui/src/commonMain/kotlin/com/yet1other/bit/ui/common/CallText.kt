package com.yet1other.bit.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.PastCall
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_length_hours
import com.yet1other.bit.resources.call_length_minutes
import com.yet1other.bit.resources.call_length_seconds
import com.yet1other.bit.resources.call_line_incoming
import com.yet1other.bit.resources.call_line_missed
import com.yet1other.bit.resources.call_line_outgoing
import com.yet1other.bit.resources.call_row_no_answer
import com.yet1other.bit.resources.call_row_talked
import com.yet1other.bit.resources.ic_call_made
import com.yet1other.bit.resources.ic_call_missed
import com.yet1other.bit.resources.ic_call_missed_outgoing
import com.yet1other.bit.resources.ic_call_received
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.stringResource

/** "45 s", "2 min 14 s", "1 h 5 min". */
@Composable
internal fun callLengthText(length: Duration): String = length.toComponents { hours, minutes, seconds, _ ->
    when {
        hours > 0 -> stringResource(Res.string.call_length_hours, hours.toInt(), minutes)
        minutes > 0 -> stringResource(Res.string.call_length_minutes, minutes, seconds)
        else -> stringResource(Res.string.call_length_seconds, seconds)
    }
}

/** In the list of chats: "Call, 2 min 14 s", "Missed call", "Outgoing call, no answer". */
@Composable
internal fun callRowText(call: PastCall): String =
    when {
        call.missed -> stringResource(Res.string.call_line_missed)
        call.talked > Duration.ZERO -> stringResource(Res.string.call_row_talked, callLengthText(call.talked))
        !call.outgoing -> stringResource(Res.string.call_line_incoming)
        call.outcome == CallOutcome.NoAnswer -> stringResource(Res.string.call_row_no_answer)
        else -> stringResource(Res.string.call_line_outgoing)
    }

/** An arrow the way the call went, bent where nobody answered. */
internal val PastCall.icon: DrawableResource
    get() =
        when {
            missed -> Res.drawable.ic_call_missed
            !outgoing -> Res.drawable.ic_call_received
            talked > Duration.ZERO || outcome == CallOutcome.Ended -> Res.drawable.ic_call_made
            else -> Res.drawable.ic_call_missed_outgoing
        }

internal val PastCall.iconColor: Color
    @Composable
    get() =
        when {
            missed -> MaterialTheme.colorScheme.error
            talked > Duration.ZERO || outcome == CallOutcome.Ended -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }

/** How long a call goes on, as a clock: "0:07", "2:14", "1:02:14". */
internal fun callClock(seconds: Int): String =
    seconds.seconds.toComponents { hours, minutes, rest, _ ->
        val end = rest.toString().padStart(2, '0')
        if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$end" else "$minutes:$end"
    }
