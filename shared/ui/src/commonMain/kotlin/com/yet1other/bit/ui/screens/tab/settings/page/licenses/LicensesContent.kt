package com.yet1other.bit.ui.screens.tab.settings.page.licenses

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.tab.settings.page.licenses.LicensesComponent
import com.yet1other.bit.feature.tab.settings.page.licenses.PreviewLicensesComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_collapsed
import com.yet1other.bit.resources.common_expanded
import com.yet1other.bit.resources.ic_description
import com.yet1other.bit.resources.ic_expand_less
import com.yet1other.bit.resources.ic_expand_more
import com.yet1other.bit.resources.ic_info
import com.yet1other.bit.resources.licenses.LicenseComponent
import com.yet1other.bit.resources.licenses.LicenseNotices
import com.yet1other.bit.resources.licenses.loadLicenseNotices
import com.yet1other.bit.resources.licenses_includes
import com.yet1other.bit.resources.licenses_intro
import com.yet1other.bit.resources.licenses_modules
import com.yet1other.bit.resources.licenses_notice
import com.yet1other.bit.resources.licenses_read_error
import com.yet1other.bit.resources.licenses_versions_vary
import com.yet1other.bit.resources.settings_licenses
import com.yet1other.bit.ui.common.GroupedListItem
import com.yet1other.bit.ui.common.GroupedListSection
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsNote
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsPage
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowIcon
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowMinHeight
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * Open-source licenses: one row per component (name; version, license and platforms). A tap opens its full
 * notice under the row (copyright, NOTICE file, bundled third-party code, modules and the license texts, which stay
 * in English); one is open at a time. The notices are the bundled resource the UI reads itself (no network).
 */
@Composable
internal fun LicensesContent(component: LicensesComponent, modifier: Modifier = Modifier) {
    val notices by produceState<Result<LicenseNotices>?>(initialValue = null) {
        value = runCatching { loadLicenseNotices() }
    }

    SettingsPage(
        title = stringResource(Res.string.settings_licenses),
        onBack = component::onBackClicked,
        modifier = modifier,
    ) {
        notices?.fold(
            onSuccess = { LicensesList(it) },
            onFailure = {
                SettingsNote(painterResource(Res.drawable.ic_info), stringResource(Res.string.licenses_read_error))
            },
        )
    }
}

@Composable
private fun LicensesList(notices: LicenseNotices) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val count = notices.components.size

    SettingsNote(
        icon = painterResource(Res.drawable.ic_info),
        text = stringResource(Res.string.licenses_intro),
        padding = PaddingValues(start = 16.dp, top = 0.dp, end = 16.dp, bottom = 16.dp),
    )
    GroupedListSection {
        notices.components.forEachIndexed { index, entry ->
            val expanded = open == entry.id
            val state = stringResource(if (expanded) Res.string.common_expanded else Res.string.common_collapsed)
            GroupedListItem(
                index = index,
                count = count,
                onClick = { open = if (expanded) null else entry.id },
                modifier = Modifier.heightIn(min = SettingsRowMinHeight).semantics { stateDescription = state },
                leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_description)) },
                trailingContent = {
                    Icon(
                        painter = painterResource(
                            if (expanded) Res.drawable.ic_expand_less else Res.drawable.ic_expand_more,
                        ),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(AppTokens.Size.icon),
                    )
                },
                supportingContent = {
                    Column {
                        Text(summary(entry))
                        if (expanded) Notice(entry, notices)
                    }
                },
            ) { Text(entry.name) }
        }
    }
}

@Composable
private fun summary(entry: LicenseComponent): String {
    val version = entry.version ?: stringResource(Res.string.licenses_versions_vary)
    return listOf(version, entry.license, entry.platforms.joinToString(", ")).joinToString(" · ")
}

/** The full notice of one component, selectable so it can be copied. */
@Composable
private fun Notice(entry: LicenseComponent, notices: LicenseNotices) {
    val textStyle = MaterialTheme.typography.bodySmall
    val licenseStyle = textStyle.copy(fontFamily = FontFamily.Monospace)
    val headingStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium)

    SelectionContainer {
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(entry.url, style = textStyle)
            entry.copyright.forEach { Text(it, style = textStyle) }
            entry.note?.let { Text(it, style = textStyle) }
            entry.notice?.let {
                Text(stringResource(Res.string.licenses_notice), style = headingStyle)
                Text(notices.text(it), style = licenseStyle)
            }
            if (entry.parts.isNotEmpty()) {
                Text(stringResource(Res.string.licenses_includes), style = headingStyle)
                entry.parts.forEach { part ->
                    Text("${part.name} (${part.license})", style = textStyle.copy(fontWeight = FontWeight.Medium))
                    part.copyright.forEach { Text(it, style = textStyle) }
                    part.note?.let { Text(it, style = textStyle) }
                    part.notice?.let { Text(notices.text(it), style = licenseStyle) }
                }
            }
            if (entry.modules.isNotEmpty()) {
                Text(stringResource(Res.string.licenses_modules), style = headingStyle)
                Text(entry.modules.joinToString("\n"), style = textStyle)
            }
            // Each text once: the Apache License covers most components and most of their parts.
            val texts = (entry.texts + entry.parts.flatMap { it.texts }).distinct()
            texts.forEach { Text(notices.text(it), style = licenseStyle) }
        }
    }
}

@Preview
@Composable
private fun LicensesLightPreview() {
    AppTheme(darkTheme = false) { LicensesContent(PreviewLicensesComponent()) }
}

@Preview
@Composable
private fun LicensesDarkPreview() {
    AppTheme(darkTheme = true) { LicensesContent(PreviewLicensesComponent()) }
}
