package com.yet1other.bit.ui.screens.tab.chats.sheet.network

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import com.yet1other.bit.feature.tab.chats.sheet.network.NetworkSheetComponent
import com.yet1other.bit.feature.tab.chats.sheet.network.PreviewNetworkSheetComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.home_battery_always_on
import com.yet1other.bit.resources.home_battery_balanced
import com.yet1other.bit.resources.home_battery_saver
import com.yet1other.bit.resources.home_network_battery
import com.yet1other.bit.resources.home_network_fast_transfer
import com.yet1other.bit.resources.home_network_in_area
import com.yet1other.bit.resources.home_network_location_off
import com.yet1other.bit.resources.home_network_nearby
import com.yet1other.bit.resources.home_network_not_allowed
import com.yet1other.bit.resources.home_network_off
import com.yet1other.bit.resources.home_network_on
import com.yet1other.bit.resources.home_network_peers
import com.yet1other.bit.resources.home_network_settings
import com.yet1other.bit.resources.home_network_title
import com.yet1other.bit.resources.home_network_via_hops
import com.yet1other.bit.resources.ic_battery_saver
import com.yet1other.bit.resources.ic_bluetooth
import com.yet1other.bit.resources.ic_bluetooth_disabled
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.resources.ic_route
import com.yet1other.bit.resources.ic_settings
import com.yet1other.bit.resources.ic_wifi_tethering
import com.yet1other.bit.resources.transport_ble
import com.yet1other.bit.ui.common.AppModalBottomSheet
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The network details sheet from the Home chip: a row for each value the Model knows (In this area, Nearby, Via hops,
 * Bluetooth mesh, Fast transfer, Battery mode) and Network settings when it can open them. A scrim tap or a swipe down
 * calls [onDismissRequest].
 */
@Composable
fun NetworkSheet(
    component: NetworkSheetComponent,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppModalBottomSheet(onDismissRequest = onDismissRequest, modifier = modifier) {
        NetworkSheetBody(component)
    }
}

@Composable
private fun NetworkSheetBody(component: NetworkSheetComponent) {
    val model by component.model.subscribeAsState()
    Column(Modifier.fillMaxWidth().padding(bottom = AppTokens.Spacing.space200)) {
        Text(
            text = stringResource(Res.string.home_network_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier.padding(
                        start = AppTokens.Spacing.space300,
                        end = AppTokens.Spacing.space300,
                        bottom = AppTokens.Spacing.space100,
                    )
                    .semantics { heading() },
        )
        model.inArea?.let {
            NetworkRow(Res.drawable.ic_radar, stringResource(Res.string.home_network_in_area), peers(it))
        }
        model.nearby?.let {
            NetworkRow(Res.drawable.ic_radar, stringResource(Res.string.home_network_nearby), peers(it))
        }
        model.viaHops?.let {
            NetworkRow(Res.drawable.ic_route, stringResource(Res.string.home_network_via_hops), peers(it))
        }
        NetworkRow(
            icon =
                if (model.bluetooth == ChatsComponent.Bluetooth.On) Res.drawable.ic_bluetooth
                else Res.drawable.ic_bluetooth_disabled,
            label = stringResource(Res.string.transport_ble),
            value =
                stringResource(
                    when (model.bluetooth) {
                        ChatsComponent.Bluetooth.On -> Res.string.home_network_on
                        ChatsComponent.Bluetooth.Off -> Res.string.home_network_off
                        ChatsComponent.Bluetooth.NotAllowed -> Res.string.home_network_not_allowed
                        ChatsComponent.Bluetooth.LocationOff -> Res.string.home_network_location_off
                    },
                ),
            error = model.bluetooth != ChatsComponent.Bluetooth.On,
        )
        model.fastTransfer?.let { on ->
            NetworkRow(
                icon = Res.drawable.ic_wifi_tethering,
                label = stringResource(Res.string.home_network_fast_transfer),
                value = stringResource(if (on) Res.string.home_network_on else Res.string.home_network_off),
            )
        }
        model.battery?.let { mode ->
            NetworkRow(
                icon = Res.drawable.ic_battery_saver,
                label = stringResource(Res.string.home_network_battery),
                value =
                    stringResource(
                        when (mode) {
                            NetworkSheetComponent.BatteryMode.Balanced -> Res.string.home_battery_balanced
                            NetworkSheetComponent.BatteryMode.BatterySaver -> Res.string.home_battery_saver
                            NetworkSheetComponent.BatteryMode.AlwaysOn -> Res.string.home_battery_always_on
                        },
                    ),
            )
        }
        if (model.canOpenNetworkSettings) {
            TextButton(
                onClick = component::onNetworkSettingsClicked,
                modifier =
                    Modifier.align(Alignment.End)
                        .padding(horizontal = AppTokens.Spacing.space200, vertical = AppTokens.Spacing.space100),
            ) {
                Icon(
                    painter = painterResource(Res.drawable.ic_settings),
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
                Text(
                    text = stringResource(Res.string.home_network_settings),
                    modifier = Modifier.padding(start = ButtonDefaults.IconSpacing),
                )
            }
        }
    }
}

@Composable private fun peers(count: Int): String = pluralStringResource(Res.plurals.home_network_peers, count, count)

/** 56 dp: icon, label (body-large), value (body-medium); one stop, read "In this area, 12 peers". */
@Composable
private fun NetworkRow(icon: DrawableResource, label: String, value: String, error: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = AppTokens.Spacing.space700)
                .semantics(mergeDescendants = true) {}
                .padding(horizontal = AppTokens.Spacing.space300, vertical = AppTokens.Spacing.space100),
        horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space200),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = if (error) colors.error else colors.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.icon),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = if (error) colors.error else colors.onSurfaceVariant,
        )
    }
}

@Preview
@Composable
private fun NetworkSheetLightPreview() {
    AppTheme(darkTheme = false) {
        Surface { NetworkSheetBody(PreviewNetworkSheetComponent()) }
    }
}

@Preview
@Composable
private fun NetworkSheetDarkPreview() {
    AppTheme(darkTheme = true) {
        Surface { NetworkSheetBody(PreviewNetworkSheetComponent()) }
    }
}
