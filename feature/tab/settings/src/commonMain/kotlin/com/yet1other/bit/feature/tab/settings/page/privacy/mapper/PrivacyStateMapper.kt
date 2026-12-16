package com.yet1other.bit.feature.tab.settings.page.privacy.mapper

import com.yet1other.bit.feature.tab.settings.page.privacy.PrivacyComponent
import com.yet1other.bit.feature.tab.settings.page.privacy.store.PrivacyStore

/** No Blocked row and no Verified section until blocking and verification exist (M5). */
internal fun PrivacyStore.State.toModel() = PrivacyComponent.Model(
    readReceipts = readReceipts,
    typingIndicator = typingIndicator,
    eraseSaved = eraseSaved,
    blocked = null,
    verified = emptyList(),
)
