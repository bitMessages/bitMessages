package com.yet1other.bit.feature.chat.sendfile

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.feature.chat.main.mapper.counterOf
import com.yet1other.bit.feature.chat.sendfile.SendFileComponent.File
import com.yet1other.bit.feature.chat.sendfile.SendFileComponent.Model
import com.yet1other.bit.feature.chat.sendfile.SendFileComponent.Output

/** For Compose previews and UI tests. */
class PreviewSendFileComponent(
    file: File = File.Ready("trail-map.pdf", 840_000),
    caption: String = "",
    sending: Boolean = false,
    notSent: Boolean = false,
    private val onOutput: (Output) -> Unit = {},
) : SendFileComponent {
    private val current =
        MutableValue(
            Model(file, caption, counterOf(caption, FileLimits.MAX_CAPTION_BYTES), canSend = false, sending, notSent)
                .withSend(),
        )
    override val model: Value<Model> = current

    override fun onCaptionChanged(caption: String) {
        current.value =
            current.value.copy(caption = caption, counter = counterOf(caption, FileLimits.MAX_CAPTION_BYTES)).withSend()
    }

    override fun onSendClicked() = onOutput(Output.Sent)

    override fun onCloseClicked() {
        if (!model.value.sending) onOutput(Output.Closed)
    }

    private fun Model.withSend(): Model = copy(canSend = !sending && file is File.Ready && counter?.over != true)
}
