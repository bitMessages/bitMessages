package com.yet1other.bit.ui.screens.tab.settings.dialog.qr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.tab.settings.dialog.qr.MyQrCodeComponent
import com.yet1other.bit.feature.tab.settings.dialog.qr.PreviewMyQrCodeComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_close
import com.yet1other.bit.resources.fingerprint
import com.yet1other.bit.resources.ob_qr_label
import com.yet1other.bit.resources.ob_qr_later
import com.yet1other.bit.resources.onboarding_fingerprint_label
import com.yet1other.bit.resources.settings_my_qr
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.FingerprintBlock
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.QrTile
import com.yet1other.bit.ui.screens.tab.settings.component.settingsButtonShapes
import org.jetbrains.compose.resources.stringResource

/**
 * C10 My QR code: your avatar with the nickname, the QR code, the fingerprint (spelled for
 * screen readers) and the "scanning comes later" note; Close. Follows a rename while open (the Model does).
 */
@Composable
internal fun MyQrCodeDialog(component: MyQrCodeComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val spelled = model.fingerprint.split(' ').filter { it.isNotEmpty() }.joinToString(", ") { it.toList().joinToString(" ") }
    val fingerprintLabel = stringResource(Res.string.onboarding_fingerprint_label, spelled)

    AlertDialog(
        onDismissRequest = component::onCloseClicked,
        modifier = modifier,
        title = { Text(stringResource(Res.string.settings_my_qr)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    model.avatar?.let { PeerAvatar(it, model.initial, AvatarSize.Medium) }
                    Text(model.nickname, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                }
                QrTile(model.qrText, stringResource(Res.string.ob_qr_label))
                FingerprintBlock(
                    label = stringResource(Res.string.fingerprint),
                    fingerprint = model.fingerprint,
                    modifier = Modifier.clearAndSetSemantics { contentDescription = fingerprintLabel },
                )
                Text(
                    text = stringResource(Res.string.ob_qr_later),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = component::onCloseClicked, shapes = settingsButtonShapes()) {
                Text(stringResource(Res.string.common_close))
            }
        },
    )
}

@Preview
@Composable
private fun MyQrCodeDialogLightPreview() {
    AppTheme(darkTheme = false) { MyQrCodeDialog(PreviewMyQrCodeComponent()) }
}

@Preview
@Composable
private fun MyQrCodeDialogDarkPreview() {
    AppTheme(darkTheme = true) { MyQrCodeDialog(PreviewMyQrCodeComponent()) }
}
