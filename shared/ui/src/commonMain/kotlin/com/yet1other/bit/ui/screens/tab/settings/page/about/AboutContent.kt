package com.yet1other.bit.ui.screens.tab.settings.page.about

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.tooling.preview.Preview
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.tab.settings.page.about.AboutComponent
import com.yet1other.bit.feature.tab.settings.page.about.PreviewAboutComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.about_protocol
import com.yet1other.bit.resources.about_version
import com.yet1other.bit.resources.ic_code
import com.yet1other.bit.resources.ic_description
import com.yet1other.bit.resources.ic_info
import com.yet1other.bit.resources.ic_lan
import com.yet1other.bit.resources.ic_lock
import com.yet1other.bit.resources.ic_open_in_new
import com.yet1other.bit.resources.settings_about
import com.yet1other.bit.resources.settings_licenses
import com.yet1other.bit.resources.settings_privacy_policy
import com.yet1other.bit.resources.settings_source_code
import com.yet1other.bit.ui.common.GroupedListItem
import com.yet1other.bit.ui.common.GroupedListSection
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsChevron
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsPage
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowIcon
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowMinHeight
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * C10 About: Version and Protocol version; Privacy policy, then Open-source licenses and Source code when the Model has
 * them (the policy and the source open in the browser). [showBack]: false when the page sits beside the settings list.
 */
@Composable
internal fun AboutContent(component: AboutComponent, modifier: Modifier = Modifier, showBack: Boolean = true) {
    val model by component.model.subscribeAsState()
    val uriHandler = LocalUriHandler.current
    val rowModifier = Modifier.heightIn(min = SettingsRowMinHeight)

    SettingsPage(
        title = stringResource(Res.string.settings_about),
        onBack = if (showBack) component::onBackClicked else null,
        modifier = modifier,
    ) {
        GroupedListSection {
            GroupedListItem(
                index = 0,
                count = 2,
                onClick = null,
                modifier = rowModifier,
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_info)) },
                supportingContent = { Text(model.version) },
            ) {
                Text(stringResource(Res.string.about_version))
            }
            GroupedListItem(
                index = 1,
                count = 2,
                onClick = null,
                modifier = rowModifier,
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_lan)) },
                supportingContent = { Text(model.protocolVersion.toString()) },
            ) {
                Text(stringResource(Res.string.about_protocol))
            }
        }

        val sourceCodeUrl = model.sourceCodeUrl
        val count = 1 + (if (model.hasLicenses) 1 else 0) + (if (sourceCodeUrl != null) 1 else 0)
        GroupedListSection {
            GroupedListItem(
                index = 0,
                count = count,
                onClick = { uriHandler.openUri(model.privacyPolicyUrl) },
                modifier = rowModifier,
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_lock)) },
                supportingContent = { Text(model.privacyPolicyUrl) },
                trailingContent = { OpenInBrowserIcon() },
            ) {
                Text(stringResource(Res.string.settings_privacy_policy))
            }
            if (model.hasLicenses) {
                GroupedListItem(
                    index = 1,
                    count = count,
                    onClick = component::onLicensesClicked,
                    modifier = rowModifier,
                    leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_description)) },
                    trailingContent = { SettingsChevron() },
                ) {
                    Text(stringResource(Res.string.settings_licenses))
                }
            }
            if (sourceCodeUrl != null) {
                GroupedListItem(
                    index = count - 1,
                    count = count,
                    onClick = { uriHandler.openUri(sourceCodeUrl) },
                    modifier = rowModifier,
                    leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_code)) },
                    supportingContent = { Text(sourceCodeUrl) },
                    trailingContent = { OpenInBrowserIcon() },
                ) {
                    Text(stringResource(Res.string.settings_source_code))
                }
            }
        }
    }
}

/** The trailing icon of a row that opens the browser. Decorative. */
@Composable
private fun OpenInBrowserIcon() {
    Icon(
        painter = painterResource(Res.drawable.ic_open_in_new),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(AppTokens.Size.icon),
    )
}

@Preview
@Composable
private fun AboutLightPreview() {
    AppTheme(darkTheme = false) { AboutContent(PreviewAboutComponent()) }
}

@Preview
@Composable
private fun AboutDarkPreview() {
    AppTheme(darkTheme = true) { AboutContent(PreviewAboutComponent(), showBack = false) }
}
