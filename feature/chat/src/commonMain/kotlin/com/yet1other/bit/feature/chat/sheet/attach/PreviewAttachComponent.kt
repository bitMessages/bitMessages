package com.yet1other.bit.feature.chat.sheet.attach

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.sheet.attach.AttachComponent.Access
import com.yet1other.bit.feature.chat.sheet.attach.AttachComponent.OriginalQuality
import com.yet1other.bit.feature.chat.sheet.attach.AttachComponent.Output
import com.yet1other.bit.feature.chat.sheet.attach.AttachComponent.Photo

/**
 * For Compose previews and UI tests: Attach.dc.html modes. Selecting photos, the quality switch and Send work as in the
 * design.
 */
class PreviewAttachComponent(
    mode: Mode = Mode.Full,
    private val onOutput: (Output) -> Unit = {},
) : AttachComponent {

    /** The design's modes: full access, partial (3 photos), none, Bluetooth only, original quality on. */
    enum class Mode {
        Full,
        Partial,
        None,
        BluetoothOnly,
        Original,
    }

    /** [original] and [compressed] sizes in bytes. */
    private class Sample(val placeholder: Int, val original: Long, val compressed: Long)

    private val samples: List<Sample> =
        listOf(
                Sample(1, 3_200_000, 800_000),
                Sample(4, 2_900_000, 700_000),
                Sample(6, 2_400_000, 600_000),
                Sample(2, 2_100_000, 600_000),
                Sample(7, 3_600_000, 900_000),
                Sample(0, 3_000_000, 700_000),
                Sample(5, 2_600_000, 700_000),
                Sample(3, 1_800_000, 500_000),
                Sample(1, 2_400_000, 600_000),
            )
            .let { all ->
                when (mode) {
                    Mode.Partial -> all.take(3)
                    Mode.None -> emptyList()
                    else -> all
                }
            }
    private val access: Access =
        when (mode) {
            Mode.Partial -> Access.Partial(3)
            Mode.None -> Access.None
            else -> Access.Full
        }
    private val bluetoothOnly = mode == Mode.BluetoothOnly
    private var original = mode == Mode.Original
    private var selection: List<Int> =
        (if (mode == Mode.Original) listOf(0, 2, 4) else listOf(0, 2)).filter { it < samples.size }

    private val current = MutableValue(modelOf())
    override val model: Value<AttachComponent.Model> = current

    override fun onPhotoClicked(index: Int) {
        if (index !in samples.indices) return
        selection = if (index in selection) selection - index else selection + index
        current.value = modelOf()
    }

    override fun onOriginalQualityClicked() {
        if (bluetoothOnly) return
        original = !original
        current.value = modelOf()
    }

    override fun onGalleryClicked() = Unit

    override fun onFilesClicked() = Unit

    override fun onManageClicked() = Unit

    override fun onAllowAccessClicked() = Unit

    override fun onSendClicked() {
        val now = current.value
        if (now.canSend) onOutput(Output.Sent(now.selected, now.totalBytes))
    }

    override fun onDismissed() = onOutput(Output.Dismissed)

    private fun bytesOf(sample: Sample): Long = if (original && !bluetoothOnly) sample.original else sample.compressed

    private fun modelOf() =
        AttachComponent.Model(
            access = access,
            photos =
                samples.mapIndexed { index, sample ->
                    Photo(
                        placeholder = sample.placeholder,
                        bytes = bytesOf(sample),
                        number = selection.indexOf(index).takeIf { it >= 0 }?.plus(1),
                    )
                },
            bluetoothOnly = bluetoothOnly && access != Access.None,
            originalQuality =
                when {
                    bluetoothOnly -> OriginalQuality.NeedsFastTransfer
                    original -> OriginalQuality.On
                    else -> OriginalQuality.Off
                },
            selected = selection.size,
            totalBytes = selection.sumOf { bytesOf(samples[it]) },
            canSend = selection.isNotEmpty(),
        )
}
