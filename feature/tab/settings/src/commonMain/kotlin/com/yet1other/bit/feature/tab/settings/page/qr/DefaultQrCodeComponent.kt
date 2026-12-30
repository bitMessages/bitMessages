package com.yet1other.bit.feature.tab.settings.page.qr

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.replaceAll
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent.Child
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent.Half
import com.yet1other.bit.feature.tab.settings.page.qr.QrCodeComponent.Output
import com.yet1other.bit.feature.tab.settings.page.qr.mine.MyQrCodeComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent
import dev.zacsweers.metro.Inject

internal class DefaultQrCodeComponent(
    componentContext: ComponentContext,
    private val myCode: MyQrCodeComponent.Factory,
    private val scan: ScanCodeComponent.Factory,
    start: Half,
    private val onOutput: (Output) -> Unit,
) : QrCodeComponent, ComponentContext by componentContext {

    private val navigation = StackNavigation<Half>()

    override val stack: Value<ChildStack<*, Child>> =
        childStack(
            source = navigation,
            serializer = Half.serializer(),
            initialConfiguration = start,
            key = "half",
            childFactory = ::child,
        )

    private fun child(half: Half, context: ComponentContext): Child =
        when (half) {
            Half.MyCode -> Child.MyCode(myCode(context))
            Half.Scan -> Child.Scan(scan(context, ScanCodeComponent.AfterVerified.ShowResult, ::onScanOutput))
        }

    private fun onScanOutput(output: ScanCodeComponent.Output) =
        when (output) {
            ScanCodeComponent.Output.Back -> onOutput(Output.Back)
            is ScanCodeComponent.Output.OpenChat -> onOutput(Output.OpenChat(output.id))
        }

    override fun onHalfClicked(half: Half) = navigation.replaceAll(half)

    override fun onBackClicked() = onOutput(Output.Back)
}

@Inject
internal class DefaultQrCodeComponentFactory(
    private val myCode: MyQrCodeComponent.Factory,
    private val scan: ScanCodeComponent.Factory,
) : QrCodeComponent.Factory {
    override fun invoke(componentContext: ComponentContext, start: Half, onOutput: (Output) -> Unit): QrCodeComponent =
        DefaultQrCodeComponent(componentContext, myCode, scan, start, onOutput)
}
