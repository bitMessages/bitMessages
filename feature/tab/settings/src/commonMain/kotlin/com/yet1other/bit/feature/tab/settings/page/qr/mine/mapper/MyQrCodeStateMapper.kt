package com.yet1other.bit.feature.tab.settings.page.qr.mine.mapper

import com.yet1other.bit.feature.tab.settings.name
import com.yet1other.bit.feature.tab.settings.page.qr.mine.MyQrCodeComponent
import com.yet1other.bit.feature.tab.settings.page.qr.mine.store.MyQrCodeStore

internal fun MyQrCodeStore.State.toModel() =
    MyQrCodeComponent.Model(
        identity = identity?.let { MyQrCodeComponent.Identity(it.name, it.avatar) },
        qrText = code?.text,
        outcome = outcome,
    )
