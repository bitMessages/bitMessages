package com.yet1other.bit.ui.screens.tab.settings.page.qr

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.tab.settings.page.qr.mine.MyQrCodeComponent
import com.yet1other.bit.feature.tab.settings.page.qr.mine.MyQrCodeComponent.Outcome
import com.yet1other.bit.feature.tab.settings.page.qr.mine.PreviewMyQrCodeComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.LocalReduceMotion
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.block_done
import com.yet1other.bit.resources.chat_blocked_body
import com.yet1other.bit.resources.common_not_saved
import com.yet1other.bit.resources.ic_block
import com.yet1other.bit.resources.ic_gpp_bad
import com.yet1other.bit.resources.ic_info
import com.yet1other.bit.resources.ic_verified
import com.yet1other.bit.resources.profile_block
import com.yet1other.bit.resources.profile_verify_different_body
import com.yet1other.bit.resources.profile_verify_different_stays_body
import com.yet1other.bit.resources.profile_verify_each_other_body
import com.yet1other.bit.resources.profile_verify_each_other_title
import com.yet1other.bit.resources.profile_verify_friends
import com.yet1other.bit.resources.profile_verify_late_body
import com.yet1other.bit.resources.profile_verify_late_title
import com.yet1other.bit.resources.profile_verify_not_verified
import com.yet1other.bit.resources.profile_verify_qr
import com.yet1other.bit.resources.profile_verify_qr_changes
import com.yet1other.bit.resources.profile_verify_show_again
import com.yet1other.bit.resources.settings_my_qr
import com.yet1other.bit.ui.common.GroupedListDefaults
import com.yet1other.bit.ui.common.PeerAvatar
import com.yet1other.bit.ui.common.peerNameSpoken
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.common.peerNameWithCode
import com.yet1other.bit.ui.screens.block.BlockPeerDialog
import com.yet1other.bit.ui.screens.tab.settings.component.settingsButtonShapes
import com.yet1other.bit.ui.screens.verify.ResultTone
import com.yet1other.bit.ui.screens.verify.VerifyButton
import com.yet1other.bit.ui.screens.verify.VerifyResultText
import com.yet1other.bit.ui.screens.verify.main.ConfirmCodeDialog
import com.yet1other.bit.ui.screens.verify.mono
import com.yet1other.bit.ui.screens.verify.rememberQrTime
import io.github.alexzhirkevich.qrose.options.QrErrorCorrectionLevel
import io.github.alexzhirkevich.qrose.rememberQrCodePainter
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * My code (Qr7 board): the code of now on a white card with your avatar in the middle, the name and the line of the 30
 * seconds. After somebody scanned it and you answered, what came of it, with "Show my code again".
 */
@Composable
internal fun MyCodeHalf(component: MyQrCodeComponent, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()
    val dialogSlot by component.dialogSlot.subscribeAsState()
    val blockSlot by component.blockSlot.subscribeAsState()
    val outcome = model.outcome
    val title = stringResource(Res.string.settings_my_qr)
    val colors = MaterialTheme.colorScheme

    Surface(
        modifier = modifier.fillMaxSize().semantics { paneTitle = title },
        color = if (outcome == null) colors.primaryContainer else GroupedListDefaults.pageColor,
        contentColor = if (outcome == null) colors.onPrimaryContainer else colors.onSurface,
    ) {
        Column {
            QrTopBar(title, onBack)
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                        )
                        .padding(
                            start = 24.dp,
                            end = 24.dp,
                            top = 16.dp,
                            bottom = if (outcome == null) HalvesPillRoom else 16.dp,
                        ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (outcome == null) Code(model.identity, model.qrText) else Ended(outcome, component)
            }
        }
    }
    when (val dialog = dialogSlot.child?.instance) {
        is MyQrCodeComponent.Dialog.ConfirmCode -> key(dialog.component) { ConfirmCodeDialog(dialog.component) }
        null -> Unit
    }
    blockSlot.child?.instance?.let { BlockPeerDialog(it) }
}

/** The card is light in both themes, so every camera reads the code. */
@Composable
private fun Code(identity: MyQrCodeComponent.Identity?, qrText: String?) {
    val time = rememberQrTime(qrText)
    AppTheme(darkTheme = false, reduceMotion = LocalReduceMotion.current) {
        val colors = MaterialTheme.colorScheme
        Surface(
            modifier = Modifier.padding(top = 8.dp).widthIn(max = 310.dp).fillMaxWidth(),
            shape = RoundedCornerShape(AppTokens.Corner.extraLargeIncreased),
            color = Color.White,
            contentColor = colors.onSurface,
            shadowElevation = AppTokens.Elevation.level2,
        ) {
            Column(
                modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 32.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).keepScreenOn(), contentAlignment = Alignment.Center) {
                    if (qrText != null) {
                        Image(
                            painter =
                                rememberQrCodePainter(qrText, errorCorrectionLevel = QrErrorCorrectionLevel.MediumHigh),
                            contentDescription = stringResource(Res.string.profile_verify_qr),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (identity != null) {
                        PeerAvatar(
                            identity.avatar,
                            identity.name.initial,
                            64.dp,
                            Modifier.background(Color.White, CircleShape).padding(4.dp),
                        )
                    }
                }
                if (identity != null) NameAndCode(identity.name)
                LinearProgressIndicator(
                    progress = { time.value },
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                    color = colors.primary,
                    trackColor = colors.surfaceContainerHighest,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }
        }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(top = 8.dp),
    ) {
        Text(
            stringResource(Res.string.profile_verify_friends),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(Res.string.profile_verify_qr_changes),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}

/** The code goes under a name that leaves it no room. */
@Composable
private fun NameAndCode(name: PeerName) {
    val spoken = peerNameSpoken(name)
    FlowRow(
        modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(peerNameText(name), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            "#${name.code}",
            style = MaterialTheme.typography.bodyLarge.mono(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            softWrap = false,
        )
    }
}

/** What came of the question about the person who scanned the code. */
@Composable
private fun ColumnScope.Ended(outcome: Outcome, component: MyQrCodeComponent) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // The kind alone: a block that was not stored is no new result.
        VerifyResultText(
            outcome.kind,
            outcome.kind.tone(),
            outcomeTitle(outcome),
            outcomeText(outcome),
            outcome.kind.icon(),
        )
        if (outcome.blockNotSaved) {
            Text(
                text = stringResource(Res.string.common_not_saved),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (outcome.canBlock) BlockButton(peerNameWithCode(outcome.name), component::onBlockClicked)
    }
    VerifyButton(
        stringResource(Res.string.profile_verify_show_again),
        main = true,
        onClick = component::onShowCodeClicked,
    )
}

/** As on the Verify page: a text button in the error colour. */
@Composable
private fun BlockButton(name: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        shapes = settingsButtonShapes(),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
    ) {
        Icon(
            painterResource(Res.drawable.ic_block),
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(stringResource(Res.string.profile_block, name))
    }
}

private fun Outcome.Kind.tone(): ResultTone =
    when (this) {
        Outcome.Kind.Verified -> ResultTone.Good
        Outcome.Kind.Different,
        Outcome.Kind.DifferentMarkStays -> ResultTone.Danger
        Outcome.Kind.Blocked,
        Outcome.Kind.TooLate -> ResultTone.Failed
    }

private fun Outcome.Kind.icon(): DrawableResource =
    when (this) {
        Outcome.Kind.Verified -> Res.drawable.ic_verified
        Outcome.Kind.Different,
        Outcome.Kind.DifferentMarkStays -> Res.drawable.ic_gpp_bad
        Outcome.Kind.Blocked -> Res.drawable.ic_block
        Outcome.Kind.TooLate -> Res.drawable.ic_info
    }

@Composable
private fun outcomeTitle(outcome: Outcome): String =
    when (outcome.kind) {
        Outcome.Kind.Verified ->
            stringResource(Res.string.profile_verify_each_other_title, peerNameWithCode(outcome.name))
        Outcome.Kind.Different,
        Outcome.Kind.DifferentMarkStays -> stringResource(Res.string.profile_verify_not_verified)
        Outcome.Kind.Blocked -> stringResource(Res.string.block_done, peerNameWithCode(outcome.name))
        Outcome.Kind.TooLate -> stringResource(Res.string.profile_verify_late_title)
    }

@Composable
private fun outcomeText(outcome: Outcome): String =
    stringResource(
        when (outcome.kind) {
            Outcome.Kind.Verified -> Res.string.profile_verify_each_other_body
            Outcome.Kind.Different -> Res.string.profile_verify_different_body
            Outcome.Kind.DifferentMarkStays -> Res.string.profile_verify_different_stays_body
            Outcome.Kind.Blocked -> Res.string.chat_blocked_body
            Outcome.Kind.TooLate -> Res.string.profile_verify_late_body
        },
        peerNameWithCode(outcome.name),
    )

@Preview
@Composable
private fun MyCodeHalfDifferentPreview() {
    AppTheme(darkTheme = false) {
        MyCodeHalf(
            PreviewMyQrCodeComponent(Outcome(Outcome.Kind.Different, PeerId(1), PeerName("Sam K.", "7C41"))),
            onBack = {},
        )
    }
}

@Preview
@Composable
private fun MyCodeHalfVerifiedDarkPreview() {
    AppTheme(darkTheme = true) {
        MyCodeHalf(
            PreviewMyQrCodeComponent(Outcome(Outcome.Kind.Verified, PeerId(1), PeerName("Sam K.", "7C41"))),
            onBack = {},
        )
    }
}
