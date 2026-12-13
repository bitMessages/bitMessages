package com.yet1other.bit.feature.tab.settings.list.mapper

import com.yet1other.bit.domain.settings.AboutInfo
import com.yet1other.bit.feature.tab.settings.dialog.qr.MyQrCodeComponent
import com.yet1other.bit.feature.tab.settings.list.SettingsComponent
import com.yet1other.bit.feature.tab.settings.list.store.SettingsStore

/** Only the rows whose dialog or page exists (Privacy, Appearance, About); no status, photo or wipe yet. */
internal fun SettingsStore.State.toModel(about: AboutInfo) = SettingsComponent.Model(
    nickname = identity?.nickname.orEmpty(),
    initial = initial(),
    colorIndex = identity?.keys?.colorIndex,
    fingerprint = identity?.keys?.fingerprint.orEmpty(),
    fingerprintOpen = fingerprintOpen,
    status = null,
    hasPhoto = false,
    canEditPhoto = false,
    canShowMyQrCode = identity != null,
    rows = listOf(
        // Blocking and verification come with M5.
        SettingsComponent.Row.Privacy(readReceipts = readReceipts, blocked = 0, verified = 0),
        SettingsComponent.Row.Appearance(theme),
        SettingsComponent.Row.About(about.version),
    ),
    canEmergencyWipe = false,
)

internal fun SettingsStore.State.toQrModel() = MyQrCodeComponent.Model(
    nickname = identity?.nickname.orEmpty(),
    initial = initial(),
    colorIndex = identity?.keys?.colorIndex,
    fingerprint = identity?.keys?.fingerprint.orEmpty(),
    qrText = identity?.keys?.qrText.orEmpty(),
)

private fun SettingsStore.State.initial(): String = identity?.nickname?.firstOrNull()?.uppercase() ?: "?"
