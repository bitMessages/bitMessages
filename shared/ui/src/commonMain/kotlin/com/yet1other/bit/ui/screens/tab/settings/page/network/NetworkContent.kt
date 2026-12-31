package com.yet1other.bit.ui.screens.tab.settings.page.network

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.tab.settings.page.network.NetworkComponent
import com.yet1other.bit.feature.tab.settings.page.network.NetworkComponent.Now
import com.yet1other.bit.feature.tab.settings.page.network.PreviewNetworkComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_clock_body
import com.yet1other.bit.resources.common_clock_title
import com.yet1other.bit.resources.home_bt_off_title
import com.yet1other.bit.resources.ic_bluetooth_disabled
import com.yet1other.bit.resources.ic_location_off
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.resources.ic_schedule
import com.yet1other.bit.resources.ic_sync
import com.yet1other.bit.resources.settings_background
import com.yet1other.bit.resources.settings_background_off
import com.yet1other.bit.resources.settings_background_on
import com.yet1other.bit.resources.settings_location_off
import com.yet1other.bit.resources.settings_near
import com.yet1other.bit.resources.settings_near_nobody
import com.yet1other.bit.resources.settings_net_allow
import com.yet1other.bit.resources.settings_net_bluetooth
import com.yet1other.bit.resources.settings_net_nobody_found
import com.yet1other.bit.resources.settings_net_now
import com.yet1other.bit.resources.settings_net_off_text
import com.yet1other.bit.resources.settings_net_over
import com.yet1other.bit.resources.settings_net_turn_on
import com.yet1other.bit.resources.settings_network
import com.yet1other.bit.resources.settings_no_bluetooth
import com.yet1other.bit.ui.common.GroupedSwitchListItem
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsGroup
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsInfoRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsPage
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowIcon
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowMinHeight
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsTone
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsWarning
import com.yet1other.bit.ui.screens.tab.settings.component.WarningButton
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** C10 Network (Settings7 board). [showBack]: false when the page sits beside the settings list. */
@Composable
internal fun NetworkContent(component: NetworkComponent, modifier: Modifier = Modifier, showBack: Boolean = true) {
    val model by component.model.subscribeAsState()
    SettingsPage(
        title = stringResource(Res.string.settings_network),
        onBack = if (showBack) component::onBackClicked else null,
        modifier = modifier,
        notSaved = component.notSaved,
    ) {
        when (model.now) {
            is Now.People,
            null -> Unit
            // No button: the app has no way to the switch.
            Now.BluetoothOff ->
                SettingsWarning(
                    icon = painterResource(Res.drawable.ic_bluetooth_disabled),
                    title = stringResource(Res.string.home_bt_off_title),
                    text = stringResource(Res.string.settings_net_off_text),
                )
            Now.NoBluetooth ->
                SettingsWarning(
                    icon = painterResource(Res.drawable.ic_bluetooth_disabled),
                    title = stringResource(Res.string.settings_no_bluetooth),
                    text = stringResource(Res.string.settings_net_off_text),
                ) {
                    WarningButton(stringResource(Res.string.settings_net_allow), component::onFixClicked)
                }
            // No button: iOS has no public link to the page of the date and time.
            Now.ClockDiffers ->
                SettingsWarning(
                    icon = painterResource(Res.drawable.ic_schedule),
                    title = stringResource(Res.string.common_clock_title),
                    text = stringResource(Res.string.common_clock_body),
                )
            Now.LocationOff ->
                SettingsWarning(
                    icon = painterResource(Res.drawable.ic_location_off),
                    title = stringResource(Res.string.settings_location_off),
                    text = stringResource(Res.string.settings_net_off_text),
                ) {
                    WarningButton(stringResource(Res.string.settings_net_turn_on), component::onFixClicked)
                }
        }

        model.now?.let { now -> SettingsGroup(stringResource(Res.string.settings_net_now)) { NowRow(now) } }

        val background = model.background
        if (background != null) {
            SettingsGroup(stringResource(Res.string.settings_net_bluetooth)) {
                GroupedSwitchListItem(
                    index = 0,
                    count = 1,
                    checked = background,
                    onCheckedChange = { component.onBackgroundToggled() },
                    modifier = Modifier.heightIn(min = SettingsRowMinHeight),
                    leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_sync), SettingsTone.Tertiary) },
                    supportingContent = {
                        Text(
                            stringResource(
                                if (background) Res.string.settings_background_on
                                else Res.string.settings_background_off,
                            ),
                        )
                    },
                ) {
                    Text(stringResource(Res.string.settings_background))
                }
            }
        }
    }
}

/**
 * "2 people near you", and under it who is only reached through other phones, when there is anybody; alone when nothing
 * is known of the first.
 */
@Composable
private fun NowRow(now: Now) {
    val people = now as? Now.People
    val over = people?.overOthers ?: 0
    val overText = if (over > 0) pluralStringResource(Res.plurals.settings_net_over, over, over) else null
    SettingsInfoRow(
        index = 0,
        count = 1,
        icon = painterResource(Res.drawable.ic_radar),
        tone = if (people != null) SettingsTone.Primary else SettingsTone.Neutral,
        supportingContent = overText?.takeIf { people?.direct != null }?.let { { Text(it) } },
    ) {
        Text(
            when (val direct = people?.direct) {
                null -> overText ?: stringResource(Res.string.settings_net_nobody_found)
                0 -> stringResource(Res.string.settings_near_nobody)
                else -> pluralStringResource(Res.plurals.settings_near, direct, direct)
            },
        )
    }
}

@Preview
@Composable
private fun NetworkLightPreview() {
    AppTheme(darkTheme = false) { NetworkContent(PreviewNetworkComponent()) }
}

@Preview
@Composable
private fun NetworkDarkPreview() {
    AppTheme(darkTheme = true) { NetworkContent(PreviewNetworkComponent()) }
}

@Preview
@Composable
private fun NetworkBluetoothOffPreview() {
    AppTheme(darkTheme = true) { NetworkContent(PreviewNetworkComponent(now = Now.BluetoothOff)) }
}

@Preview
@Composable
private fun NetworkNoBluetoothPreview() {
    AppTheme(darkTheme = false) { NetworkContent(PreviewNetworkComponent(now = Now.NoBluetooth, background = false)) }
}

@Preview
@Composable
private fun NetworkClockLightPreview() {
    AppTheme(darkTheme = false) { NetworkContent(PreviewNetworkComponent(now = Now.ClockDiffers)) }
}

@Preview
@Composable
private fun NetworkClockDarkPreview() {
    AppTheme(darkTheme = true) { NetworkContent(PreviewNetworkComponent(now = Now.ClockDiffers)) }
}
