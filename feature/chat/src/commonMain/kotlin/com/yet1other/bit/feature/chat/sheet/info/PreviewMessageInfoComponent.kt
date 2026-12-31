package com.yet1other.bit.feature.chat.sheet.info

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.DayLabel
import com.yet1other.bit.feature.chat.MessageStatus
import com.yet1other.bit.feature.chat.Moment
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.sheet.info.MessageInfoComponent.Path
import com.yet1other.bit.feature.chat.sheet.info.MessageInfoComponent.Step
import com.yet1other.bit.feature.chat.sheet.info.MessageInfoComponent.StepKind

/** For Compose previews and UI tests: the design's sheet (read, via 2 hops over Bluetooth). */
class PreviewMessageInfoComponent(
    model: MessageInfoComponent.Model = SAMPLE,
    private val onDismissedCallback: () -> Unit = {},
) : MessageInfoComponent {

    override val model: Value<MessageInfoComponent.Model> = MutableValue(model)

    override fun onDismissed() = onDismissedCallback()

    companion object {
        val SAMPLE: MessageInfoComponent.Model =
            MessageInfoComponent.Model(
                body = ChatComponent.Body.Text("Yes, at the east side near the water point"),
                mine = true,
                status = MessageStatus.Read,
                at = Moment(DayLabel.Today, "14:03"),
                steps =
                    listOf(
                        Step(StepKind.Sent, Moment(DayLabel.Today, "14:03")),
                        Step(StepKind.Delivered, Moment(DayLabel.Today, "14:03")),
                        Step(StepKind.Read, Moment(DayLabel.Today, "14:04")),
                    ),
                transport = ChatComponent.Transport.Bluetooth,
                path = Path.ViaHops(2),
            )

        /** What the Default shows today: one status row and its time. */
        val TODAY: MessageInfoComponent.Model =
            SAMPLE.copy(
                status = MessageStatus.Delivered,
                steps = emptyList(),
                transport = null,
                path = null,
            )
    }
}
