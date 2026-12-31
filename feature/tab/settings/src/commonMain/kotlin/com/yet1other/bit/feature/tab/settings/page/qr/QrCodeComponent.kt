package com.yet1other.bit.feature.tab.settings.page.qr

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.tab.settings.page.qr.mine.MyQrCodeComponent
import com.yet1other.bit.feature.verify.scan.ScanCodeComponent
import kotlinx.serialization.Serializable

/**
 * The QR page of Settings: My code and Scan, one at a time. The other half does not exist meanwhile, so the camera runs
 * only for Scan, and the code of this phone, which is good once, is there only for My code (ADR-013). A full page in
 * the `ChildSlot` of the component that shows it.
 */
interface QrCodeComponent {
    /** Always one child. */
    val stack: Value<ChildStack<*, Child>>

    fun onHalfClicked(half: Half)

    /** Back on the page and of the system. */
    fun onBackClicked()

    @Serializable
    enum class Half {
        MyCode,
        Scan,
    }

    sealed interface Child {
        class MyCode(val component: MyQrCodeComponent) : Child

        class Scan(val component: ScanCodeComponent) : Child
    }

    sealed interface Output {
        data object Back : Output

        /** Message to somebody you just verified. */
        data class OpenChat(val id: ChatId) : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            start: Half,
            onOutput: (Output) -> Unit,
        ): QrCodeComponent
    }
}

val QrCodeComponent.Child.half: QrCodeComponent.Half
    get() =
        when (this) {
            is QrCodeComponent.Child.MyCode -> QrCodeComponent.Half.MyCode
            is QrCodeComponent.Child.Scan -> QrCodeComponent.Half.Scan
        }
