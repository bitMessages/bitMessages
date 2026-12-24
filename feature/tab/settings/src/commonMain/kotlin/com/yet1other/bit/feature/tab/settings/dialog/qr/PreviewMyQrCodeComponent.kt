package com.yet1other.bit.feature.tab.settings.dialog.qr

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.Avatar

/** For Compose previews and UI tests. */
class PreviewMyQrCodeComponent : MyQrCodeComponent {
    override val model: Value<MyQrCodeComponent.Model> = MutableValue(
        MyQrCodeComponent.Model(
            nickname = "Ruslan",
            initial = "R",
            avatar = Avatar.Shape(index = 19, color = 15),
            fingerprint = "3F2A 9C1E 77B0 D45A 0E8C 21F7 B9A3 6D0C",
            qrText = "bitmessage:fp:3f2a",
        ),
    )

    override fun onCloseClicked() = Unit
}
