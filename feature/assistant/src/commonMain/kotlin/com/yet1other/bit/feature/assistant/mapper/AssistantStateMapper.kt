package com.yet1other.bit.feature.assistant.mapper

import com.yet1other.bit.domain.assistant.AssistantMessage
import com.yet1other.bit.domain.assistant.ModelState
import com.yet1other.bit.domain.assistant.ReplyEnd
import com.yet1other.bit.feature.assistant.AssistantComponent.Message
import com.yet1other.bit.feature.assistant.AssistantComponent.Model
import com.yet1other.bit.feature.assistant.AssistantComponent.Sheet
import com.yet1other.bit.feature.assistant.AssistantComponent.Status
import com.yet1other.bit.feature.assistant.AssistantComponent.Writing
import com.yet1other.bit.feature.assistant.store.AssistantStore
import com.yet1other.bit.feature.assistant.store.canSend
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

internal fun AssistantStore.State.toModel(zone: TimeZone, sheet: Sheet?): Model = Model(
    assistant = assistant,
    status = status(),
    messages = messages.map { it.toMessage(zone) },
    writing = writing?.let { Writing(it, writingTool) },
    text = text,
    canSend = canSend(),
    answering = writing != null,
    style = settings.style,
    sheet = sheet,
)

internal fun AssistantStore.State.status(): Status = when {
    !enabled -> Status.Off
    else -> when (val state = modelState) {
        ModelState.Checking -> Status.Checking
        ModelState.Ready -> Status.Ready
        is ModelState.Preparing -> Status.Preparing(state.inProgress, state.canStart)
        is ModelState.Unavailable -> Status.Unavailable(state.reason)
    }
}

private fun AssistantMessage.toMessage(zone: TimeZone): Message {
    val time = clockOf(at, zone)
    return when {
        newChat -> Message.NewChat(id, time)
        mine -> Message.Question(id, text, time)
        else -> Message.Reply(
            id = id,
            text = text,
            time = time,
            model = model,
            tool = tool,
            stopped = end == ReplyEnd.Stopped,
            error = (end as? ReplyEnd.Failed)?.error,
        )
    }
}

/** "14:03": 24 h, as in the other chats. */
internal fun clockOf(at: Instant, zone: TimeZone): String {
    val local = at.toLocalDateTime(zone)
    return "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
}
