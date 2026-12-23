package com.yet1other.bit.feature.tab.settings.dialog.qr

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.Avatar

/**
 * C10 My QR code dialog: your avatar, the nickname, the QR code and the fingerprint. The QR text
 * is a fingerprint placeholder until verification (M5) defines it.
 */
interface MyQrCodeComponent {
    val model: Value<Model>

    fun onCloseClicked()

    data class Model(
        val nickname: String,
        val initial: String,
        val avatar: Avatar?,
        /** 8 groups of 4 hex digits. */
        val fingerprint: String,
        val qrText: String,
    )

    fun interface Factory {
        /** [model]: the identity as the parent knows it, so the dialog follows a rename. */
        operator fun invoke(
            componentContext: ComponentContext,
            model: Value<Model>,
            onClose: () -> Unit,
        ): MyQrCodeComponent
    }
}
