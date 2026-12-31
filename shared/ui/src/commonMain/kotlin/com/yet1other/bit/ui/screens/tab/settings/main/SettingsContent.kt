package com.yet1other.bit.ui.screens.tab.settings.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.feature.tab.settings.main.PreviewSettingsComponent
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.FullPage
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Me
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Near
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Notifying
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Page
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Row
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent.Sheet
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_clock_title
import com.yet1other.bit.resources.data_title
import com.yet1other.bit.resources.home_bt_off_title
import com.yet1other.bit.resources.ic_archive
import com.yet1other.bit.resources.ic_bluetooth
import com.yet1other.bit.resources.ic_bookmark
import com.yet1other.bit.resources.ic_delete_forever
import com.yet1other.bit.resources.ic_edit
import com.yet1other.bit.resources.ic_info
import com.yet1other.bit.resources.ic_lock
import com.yet1other.bit.resources.ic_notifications
import com.yet1other.bit.resources.ic_palette
import com.yet1other.bit.resources.ic_public
import com.yet1other.bit.resources.ic_qr_code
import com.yet1other.bit.resources.ic_qr_code_scanner
import com.yet1other.bit.resources.ic_storage
import com.yet1other.bit.resources.profile_edit_title
import com.yet1other.bit.resources.saved_title
import com.yet1other.bit.resources.settings_about
import com.yet1other.bit.resources.settings_appearance
import com.yet1other.bit.resources.settings_archived
import com.yet1other.bit.resources.settings_blocked_value
import com.yet1other.bit.resources.settings_language
import com.yet1other.bit.resources.settings_language_name
import com.yet1other.bit.resources.settings_location_off
import com.yet1other.bit.resources.settings_my_qr
import com.yet1other.bit.resources.settings_near
import com.yet1other.bit.resources.settings_near_nobody
import com.yet1other.bit.resources.settings_network
import com.yet1other.bit.resources.settings_no_bluetooth
import com.yet1other.bit.resources.settings_no_recovery
import com.yet1other.bit.resources.settings_notifications
import com.yet1other.bit.resources.settings_off
import com.yet1other.bit.resources.settings_off_in_system
import com.yet1other.bit.resources.settings_on
import com.yet1other.bit.resources.settings_privacy
import com.yet1other.bit.resources.settings_qr_scan_title
import com.yet1other.bit.resources.settings_title
import com.yet1other.bit.resources.settings_wipe
import com.yet1other.bit.resources.settings_wipe_summary
import com.yet1other.bit.resources.theme_dark
import com.yet1other.bit.resources.theme_light
import com.yet1other.bit.resources.theme_system_summary
import com.yet1other.bit.ui.common.AppPageSlot
import com.yet1other.bit.ui.common.DetailsTile
import com.yet1other.bit.ui.common.DetailsTiles
import com.yet1other.bit.ui.common.GroupedListDefaults
import com.yet1other.bit.ui.common.LocalFloatingBarInsets
import com.yet1other.bit.ui.common.NotSavedSnackbar
import com.yet1other.bit.ui.common.isLargeText
import com.yet1other.bit.ui.common.peerNameText
import com.yet1other.bit.ui.screens.avatar.AvatarButton
import com.yet1other.bit.ui.screens.avatar.AvatarPickerSheet
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsChevron
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsGroup
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsNavRow
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowIcon
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsTone
import com.yet1other.bit.ui.screens.tab.settings.page.profile.EditProfileContent
import com.yet1other.bit.ui.screens.tab.settings.page.qr.QrCodeContent
import com.yet1other.bit.ui.screens.verify.mono
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * C10 Settings (Settings-new board): you on the primary container, three tiles about you and the groups of rows. Once
 * you are scrolled away, a bar with the title alone fades in. [selected]: the page open beside the list on a wide
 * window; its row shows as selected.
 */
@Composable
internal fun SettingsContent(
    component: SettingsComponent,
    modifier: Modifier = Modifier,
    selected: Page? = null,
) {
    AppPageSlot(
        slot = component.pageSlot,
        backHandler = component.backHandler,
        onBack = { page ->
            when (page) {
                is FullPage.QrCode -> page.component.onBackClicked()
                is FullPage.EditProfile -> page.component.onBackClicked()
            }
        },
        page = { page ->
            when (page) {
                is FullPage.QrCode -> QrCodeContent(page.component)
                is FullPage.EditProfile -> EditProfileContent(page.component)
            }
        },
        modifier = modifier,
    ) {
        SettingsList(component, selected)
    }

    val sheetSlot by component.sheetSlot.subscribeAsState()
    when (val sheet = sheetSlot.child?.instance) {
        is Sheet.AvatarPicker -> AvatarPickerSheet(sheet.component)
        null -> Unit
    }
}

@Composable
private fun SettingsList(component: SettingsComponent, selected: Page?) {
    val model by component.model.subscribeAsState()
    val title = stringResource(Res.string.settings_title)
    val scroll = rememberScrollState()
    val barFrom = with(LocalDensity.current) { BarFrom.roundToPx() }
    val scrolled by remember(barFrom) { derivedStateOf { scroll.value > barFrom } }

    Box(Modifier.fillMaxSize().background(GroupedListDefaults.pageColor).semantics { paneTitle = title }) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Hero(model.me, model.near, title, component::onAvatarClicked)
            Column(
                Modifier.windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                    )
                    .padding(bottom = LocalFloatingBarInsets.current.room)
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            ) {
                DetailsTiles {
                    Tile(
                        Res.drawable.ic_qr_code,
                        stringResource(Res.string.settings_my_qr),
                        component::onMyQrCodeClicked,
                    )
                    Tile(
                        Res.drawable.ic_qr_code_scanner,
                        stringResource(Res.string.settings_qr_scan_title),
                        component::onScanClicked,
                    )
                    Tile(
                        Res.drawable.ic_edit,
                        stringResource(Res.string.profile_edit_title),
                        component::onEditProfileClicked,
                    )
                }
                Spacer(Modifier.height(16.dp))
                model.groups.forEach { rows ->
                    SettingsGroup(
                        hint = stringResource(Res.string.settings_no_recovery).takeIf { Row.EmergencyWipe in rows },
                    ) {
                        rows.forEachIndexed { index, row ->
                            RowItem(row, index, rows.size, isSelected = selected != null && row.page == selected) {
                                component.onRowClicked(row)
                            }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(visible = scrolled, enter = fadeIn(BarFade), exit = fadeOut(BarFade)) { TitleBar(title) }
        NotSavedSnackbar(
            component.notSaved,
            Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                )
                .padding(bottom = LocalFloatingBarInsets.current.current)
                .padding(16.dp),
        )
    }
}

private val BarFrom = 180.dp

/** With reduced motion too. */
private val BarFade = tween<Float>(durationMillis = 150, easing = LinearEasing)

/**
 * The title alone, over a page color that ends in nothing. The tab has its heading at the top, so screen readers skip
 * this one.
 */
@Composable
private fun TitleBar(title: String) {
    val color = GroupedListDefaults.pageColor
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .drawBehind {
                    val fade = 16.dp.toPx()
                    drawRect(
                        Brush.verticalGradient(
                            listOf(color, color.copy(alpha = 0f)),
                            startY = size.height - fade,
                            endY = size.height,
                        ),
                    )
                }
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp)
                .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    }
}

/**
 * You as others see you: the avatar, the name, the code and how many are near. The colour goes under the status bar.
 */
@Composable
private fun Hero(me: Me?, near: Near?, title: String, onAvatarClicked: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .clip(
                    RoundedCornerShape(
                        bottomStart = AppTokens.Corner.extraLargeIncreased,
                        bottomEnd = AppTokens.Corner.extraLargeIncreased,
                    ),
                )
                .background(colors.primaryContainer)
                .drawBehind {
                    val radius = 230.dp.toPx()
                    drawCircle(
                        colors.primary.copy(alpha = 0.1f),
                        radius,
                        Offset(size.width / 2, radius - 150.dp.toPx()),
                    )
                }
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // The tab's heading for screen readers.
        Spacer(
            Modifier.size(1.dp).semantics {
                heading()
                contentDescription = title
            },
        )
        CompositionLocalProvider(LocalContentColor provides colors.onPrimaryContainer) {
            AvatarButton(
                avatar = me?.avatar,
                initial = me?.name?.initial.orEmpty(),
                ringColor = colors.primaryContainer,
                onClick = onAvatarClicked,
                size = 112.dp,
                badgeSize = 36.dp,
                badgeColor = colors.primary,
            )
            // The places stay while the identity is read, so nothing jumps.
            Text(
                text = me?.name?.let { peerNameText(it) }.orEmpty(),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            CodeAndNear(me?.name?.code.orEmpty(), near)
        }
    }
}

/** "#3F2A · 4 people near you", the code alone when nothing is known; large text drops the dot and wraps. */
@Composable
private fun CodeAndNear(code: String, near: Near?) {
    val spelled = code.toList().joinToString(" ")
    FlowRow(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (code.isNotEmpty()) {
            Text(
                "#$code",
                Modifier.semantics { contentDescription = spelled },
                style = MaterialTheme.typography.bodyMedium.mono(),
                softWrap = false,
            )
            if (near != null && !isLargeText)
                Text("·", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.bodyLarge)
        }
        if (near != null) Text(nearText(near), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun nearText(near: Near): String =
    when (near) {
        is Near.People ->
            if (near.count == 0) stringResource(Res.string.settings_near_nobody)
            else pluralStringResource(Res.plurals.settings_near, near.count, near.count)
        Near.BluetoothOff -> stringResource(Res.string.home_bt_off_title)
        Near.NoBluetooth -> stringResource(Res.string.settings_no_bluetooth)
        Near.LocationOff -> stringResource(Res.string.settings_location_off)
        Near.ClockDiffers -> stringResource(Res.string.common_clock_title)
    }

@Composable
private fun Tile(icon: DrawableResource, text: String, onClick: () -> Unit) =
    DetailsTile(icon, text, label = text, onClick)

@Composable
private fun RowItem(row: Row, index: Int, count: Int, isSelected: Boolean, onClick: () -> Unit) {
    val look = row.look
    SettingsNavRow(
        index = index,
        count = count,
        title = stringResource(look.title),
        titleColor = if (row == Row.EmergencyWipe) MaterialTheme.colorScheme.error else Color.Unspecified,
        onClick = onClick,
        modifier = Modifier.heightIn(min = 56.dp),
        selected = isSelected,
        leadingContent = { SettingsRowIcon(painterResource(look.icon), look.tone) },
        value = row.value(),
        valueColor = if (row.isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        supportingContent =
            if (row == Row.EmergencyWipe) {
                { Text(stringResource(Res.string.settings_wipe_summary)) }
            } else {
                null
            },
        trailingContent = { SettingsChevron() },
    )
}

private class Look(val icon: DrawableResource, val title: StringResource, val tone: SettingsTone)

private val Row.look: Look
    get() =
        when (this) {
            Row.Saved -> Look(Res.drawable.ic_bookmark, Res.string.saved_title, SettingsTone.Primary)
            is Row.Archived -> Look(Res.drawable.ic_archive, Res.string.settings_archived, SettingsTone.Primary)
            is Row.Notifications ->
                Look(Res.drawable.ic_notifications, Res.string.settings_notifications, SettingsTone.Secondary)
            is Row.Privacy -> Look(Res.drawable.ic_lock, Res.string.settings_privacy, SettingsTone.Secondary)
            Row.DataStorage -> Look(Res.drawable.ic_storage, Res.string.data_title, SettingsTone.Secondary)
            is Row.Appearance -> Look(Res.drawable.ic_palette, Res.string.settings_appearance, SettingsTone.Secondary)
            is Row.Network -> Look(Res.drawable.ic_bluetooth, Res.string.settings_network, SettingsTone.Tertiary)
            Row.Language -> Look(Res.drawable.ic_public, Res.string.settings_language, SettingsTone.Tertiary)
            is Row.About -> Look(Res.drawable.ic_info, Res.string.settings_about, SettingsTone.Neutral)
            Row.EmergencyWipe -> Look(Res.drawable.ic_delete_forever, Res.string.settings_wipe, SettingsTone.Error)
        }

private val Row.isProblem: Boolean
    get() = this is Row.Network && problem != null || this is Row.Notifications && state == Notifying.OffInSystem

/** Null: nothing to say in short. */
@Composable
private fun Row.value(): String? =
    when (this) {
        is Row.Archived -> count.takeIf { it > 0 }?.toString()
        is Row.Notifications ->
            when (state) {
                Notifying.On -> stringResource(Res.string.settings_on)
                Notifying.Off -> stringResource(Res.string.settings_off)
                Notifying.OffInSystem -> stringResource(Res.string.settings_off_in_system)
                null -> null
            }
        is Row.Privacy ->
            if (blocked > 0) pluralStringResource(Res.plurals.settings_blocked_value, blocked, blocked) else null
        is Row.Appearance ->
            stringResource(
                when (theme) {
                    ThemeMode.System -> Res.string.theme_system_summary
                    ThemeMode.Light -> Res.string.theme_light
                    ThemeMode.Dark -> Res.string.theme_dark
                },
            )
        is Row.Network -> problem?.let { nearText(it) }
        Row.Language -> stringResource(Res.string.settings_language_name)
        is Row.About -> version
        Row.Saved,
        Row.DataStorage,
        Row.EmergencyWipe -> null
    }

/** The page the row opens beside the list. */
private val Row.page: Page?
    get() =
        when (this) {
            is Row.Notifications -> Page.Notifications
            is Row.Privacy -> Page.Privacy
            Row.DataStorage -> Page.DataStorage
            is Row.Appearance -> Page.Appearance
            is Row.Network -> Page.Network
            is Row.About -> Page.About
            Row.Saved,
            is Row.Archived,
            Row.Language,
            Row.EmergencyWipe -> null
        }

@Preview(heightDp = 1100)
@Composable
private fun SettingsLightPreview() {
    AppTheme(darkTheme = false) { SettingsContent(PreviewSettingsComponent()) }
}

@Preview(heightDp = 1100)
@Composable
private fun SettingsDarkPreview() {
    AppTheme(darkTheme = true) { SettingsContent(PreviewSettingsComponent()) }
}

@Preview(heightDp = 1100)
@Composable
private fun SettingsProblemsPreview() {
    AppTheme(darkTheme = false) {
        SettingsContent(
            PreviewSettingsComponent(near = Near.NoBluetooth, notifying = Notifying.OffInSystem),
            selected = Page.About,
        )
    }
}

@Preview(heightDp = 1600, fontScale = 2f)
@Composable
private fun SettingsLargeTextPreview() {
    AppTheme(darkTheme = true) { SettingsContent(PreviewSettingsComponent()) }
}
