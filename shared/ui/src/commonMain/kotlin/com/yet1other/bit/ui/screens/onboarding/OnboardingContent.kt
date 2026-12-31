package com.yet1other.bit.ui.screens.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.onboarding.OnboardingComponent
import com.yet1other.bit.feature.onboarding.OnboardingComponent.Step
import com.yet1other.bit.feature.onboarding.PreviewOnboardingComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.action_back
import com.yet1other.bit.resources.ic_arrow_back
import com.yet1other.bit.resources.ic_bluetooth_disabled
import com.yet1other.bit.resources.ic_location_off
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.resources.ob_location_title
import com.yet1other.bit.resources.ob_refused_android
import com.yet1other.bit.resources.ob_refused_ios
import com.yet1other.bit.resources.ob_refused_title
import com.yet1other.bit.resources.ob_step
import com.yet1other.bit.resources.ob_welcome_body
import com.yet1other.bit.resources.ob_welcome_title
import com.yet1other.bit.resources.onboarding_location_body
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.NotSavedSnackbar
import com.yet1other.bit.ui.common.isApplePlatform
import com.yet1other.bit.ui.screens.avatar.AvatarPickerSheet
import com.yet1other.bit.ui.screens.onboarding.component.HowItWorksStep
import com.yet1other.bit.ui.screens.onboarding.component.IdentityStep
import com.yet1other.bit.ui.screens.onboarding.component.MyQrCodeStep
import com.yet1other.bit.ui.screens.onboarding.component.OnboardingButtons
import com.yet1other.bit.ui.screens.onboarding.component.OnboardingHero
import com.yet1other.bit.ui.screens.onboarding.component.PermissionsStep
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * C1 onboarding (Onboarding.dc.html, Onboarding-states.dc.html): a 64 dp top line with the tonal Back button and "Step
 * N of 4", the step (scrolls; padding 16 32), and the buttons at the bottom. Steps: Welcome, How messages travel,
 * Permissions, Bluetooth refused, Location off (Android 10 and 11), Create your identity, Your QR code.
 */
@Composable
fun OnboardingContent(component: OnboardingComponent, modifier: Modifier = Modifier) {
    val model by component.model.subscribeAsState()

    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        // safeDrawing includes the keyboard, so the buttons stay above it on the identity step.
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 4.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (model.canGoBack) {
                    CircleIconButton(
                        painter = painterResource(Res.drawable.ic_arrow_back),
                        contentDescription = stringResource(Res.string.action_back),
                        onClick = component::onBackClicked,
                        enabled = !model.busy,
                        elevated = false,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = stringResource(Res.string.ob_step, model.stepNumber),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(
                modifier =
                    Modifier.weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 32.dp, top = 16.dp, end = 32.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (model.step) {
                    Step.Welcome ->
                        OnboardingHero(Res.drawable.ic_radar, Res.string.ob_welcome_title, Res.string.ob_welcome_body)
                    Step.HowItWorks -> HowItWorksStep()
                    Step.Permissions -> PermissionsStep()
                    Step.BluetoothRefused ->
                        OnboardingHero(
                            icon = Res.drawable.ic_bluetooth_disabled,
                            title = Res.string.ob_refused_title,
                            body = if (isApplePlatform) Res.string.ob_refused_ios else Res.string.ob_refused_android,
                            error = true,
                        )
                    Step.LocationOff ->
                        OnboardingHero(
                            icon = Res.drawable.ic_location_off,
                            title = Res.string.ob_location_title,
                            body = Res.string.onboarding_location_body,
                            error = true,
                        )
                    Step.Identity -> IdentityStep(model, component)
                    Step.MyQrCode -> MyQrCodeStep(model)
                }
            }
            NotSavedSnackbar(component.notSaved, Modifier.fillMaxWidth().padding(horizontal = 32.dp))
            OnboardingButtons(model, component)
        }
    }

    val sheet by component.sheetSlot.subscribeAsState()
    when (val instance = sheet.child?.instance) {
        is OnboardingComponent.Sheet.AvatarPicker -> AvatarPickerSheet(instance.component)
        null -> Unit
    }
}

@Preview
@Composable
private fun OnboardingWelcomePreview() {
    AppTheme(darkTheme = false) { OnboardingContent(PreviewOnboardingComponent()) }
}

@Preview
@Composable
private fun OnboardingWelcomeDarkPreview() {
    AppTheme(darkTheme = true) { OnboardingContent(PreviewOnboardingComponent()) }
}

@Preview
@Composable
private fun OnboardingHowPreview() {
    AppTheme(darkTheme = false) { OnboardingContent(PreviewOnboardingComponent(Step.HowItWorks)) }
}

@Preview
@Composable
private fun OnboardingPermissionsPreview() {
    AppTheme(darkTheme = true) { OnboardingContent(PreviewOnboardingComponent(Step.Permissions)) }
}

@Preview
@Composable
private fun OnboardingRefusedPreview() {
    AppTheme(darkTheme = false) { OnboardingContent(PreviewOnboardingComponent(Step.BluetoothRefused)) }
}

@Preview
@Composable
private fun OnboardingLocationOffPreview() {
    AppTheme(darkTheme = true) { OnboardingContent(PreviewOnboardingComponent(Step.LocationOff)) }
}

@Preview
@Composable
private fun OnboardingIdentityPreview() {
    AppTheme(darkTheme = false) { OnboardingContent(PreviewOnboardingComponent(Step.Identity)) }
}

@Preview
@Composable
private fun OnboardingIdentityDarkPreview() {
    AppTheme(darkTheme = true) {
        OnboardingContent(PreviewOnboardingComponent(Step.Identity, avatar = Avatar.Emoji(index = 5, color = 27)))
    }
}

@Preview
@Composable
private fun OnboardingQrPreview() {
    AppTheme(darkTheme = false) { OnboardingContent(PreviewOnboardingComponent(Step.MyQrCode)) }
}
