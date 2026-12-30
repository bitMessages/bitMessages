package com.yet1other.bit.feature.tab.settings.page.qr

import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent.Half
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent.Output
import com.yet1other.bit.feature.tab.settings.page.qr.mine.MyQrCodeComponent
import com.yet1other.bit.feature.tab.settings.page.qr.mine.PreviewMyQrCodeComponent
import com.yet1other.bit.feature.verify.scan.PreviewScanCodeComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent

/** For Compose previews and UI tests: both halves; the pill goes from one to the other. */
class PreviewQrCodeComponent(
    start: Half = Half.MyCode,
    private val mine: MyQrCodeComponent = PreviewMyQrCodeComponent(),
    private val scan: ScanCodeComponent = PreviewScanCodeComponent(),
    private val onOutput: (Output) -> Unit = {},
) : QrCodeComponent {
    private val halves = MutableValue(stackOf(start))
    override val stack: Value<ChildStack<*, QrCodeComponent.Child>> = halves

    override fun onHalfClicked(half: Half) {
        halves.value = stackOf(half)
    }

    override fun onBackClicked() = onOutput(Output.Back)

    private fun stackOf(half: Half): ChildStack<Any, QrCodeComponent.Child> {
        val child =
            when (half) {
                Half.MyCode -> QrCodeComponent.Child.MyCode(mine)
                Half.Scan -> QrCodeComponent.Child.Scan(scan)
            }
        return ChildStack(Child.Created(configuration = half, instance = child))
    }
}
