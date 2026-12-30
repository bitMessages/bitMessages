package com.yet1other.bit.ui.screens.onboarding.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.onboarding.OnboardingComponent
import com.yet1other.bit.feature.onboarding.OnboardingComponent.Step
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.action_allow
import com.yet1other.bit.resources.action_continue
import com.yet1other.bit.resources.action_open_location
import com.yet1other.bit.resources.action_open_settings_android
import com.yet1other.bit.resources.action_open_settings_ios
import com.yet1other.bit.resources.action_show_qr
import com.yet1other.bit.resources.action_start
import com.yet1other.bit.resources.ic_arrow_forward
import com.yet1other.bit.resources.ic_check
import com.yet1other.bit.resources.ic_qr_code
import com.yet1other.bit.resources.ic_settings
import com.yet1other.bit.ui.common.AppLoadingIndicator
import com.yet1other.bit.ui.common.isApplePlatform
import com.yet1other.bit.ui.common.rememberAppMotion
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** M3 Expressive shapes for a button [height]; no corner morph under reduce motion (A11y-motion). */
@Composable
internal fun onboardingButtonShapes(height: Dp): ButtonShapes {
    val shapes = ButtonDefaults.shapesFor(height)
    return if (rememberAppMotion().reduceMotion) ButtonDefaults.shapes(shapes.shape, shapes.shape) else shapes
}

/**
 * The bottom of every step (padding 16 32, 8 dp apart): "Show my QR code" (outlined, medium) on the identity step, then
 * the primary button (filled, medium, full width) with the step's icon. While [OnboardingComponent.Model.busy] both are
 * disabled and the primary shows the loading indicator.
 */
@Composable
internal fun OnboardingButtons(
    model: OnboardingComponent.Model,
    component: OnboardingComponent,
    modifier: Modifier = Modifier,
) {
    val height = ButtonDefaults.MediumContainerHeight
    val iconSize = ButtonDefaults.iconSizeFor(height)
    val textStyle = ButtonDefaults.textStyleFor(height)
    Column(
        modifier = modifier.fillMaxWidth().padding(start = 32.dp, top = 16.dp, end = 32.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (model.step == Step.Identity) {
            OutlinedButton(
                onClick = component::onSecondaryClicked,
                shapes = onboardingButtonShapes(height),
                modifier = Modifier.fillMaxWidth().heightIn(min = height),
                enabled = !model.busy,
                contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
            ) {
                Icon(
                    painterResource(Res.drawable.ic_qr_code),
                    contentDescription = null,
                    modifier = Modifier.size(iconSize),
                )
                Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
                Text(stringResource(Res.string.action_show_qr), style = textStyle)
            }
        }
        val icon = primaryIcon(model.step)
        Button(
            onClick = component::onPrimaryClicked,
            shapes = onboardingButtonShapes(height),
            modifier = Modifier.fillMaxWidth().heightIn(min = height),
            enabled = !model.busy,
            contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = icon != null || model.busy),
        ) {
            if (model.busy) {
                AppLoadingIndicator(Modifier.size(iconSize))
                Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
            } else if (icon != null) {
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(iconSize))
                Spacer(Modifier.size(ButtonDefaults.iconSpacingFor(height)))
            }
            Text(stringResource(primaryLabel(model.step)), style = textStyle)
        }
    }
}

private fun primaryLabel(step: Step): StringResource =
    when (step) {
        Step.Welcome,
        Step.HowItWorks -> Res.string.action_continue
        Step.Permissions -> Res.string.action_allow
        Step.BluetoothRefused ->
            if (isApplePlatform) Res.string.action_open_settings_ios else Res.string.action_open_settings_android
        Step.LocationOff -> Res.string.action_open_location
        Step.Identity,
        Step.MyQrCode -> Res.string.action_start
    }

/** Continue: arrow_forward; Allow: check; the settings steps: settings; Start: no icon. */
private fun primaryIcon(step: Step): DrawableResource? =
    when (step) {
        Step.Welcome,
        Step.HowItWorks -> Res.drawable.ic_arrow_forward
        Step.Permissions -> Res.drawable.ic_check
        Step.BluetoothRefused,
        Step.LocationOff -> Res.drawable.ic_settings
        Step.Identity,
        Step.MyQrCode -> null
    }
