package com.yet1other.bit.ui.screens.tab.settings.page.licenses

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.heading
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
import com.yet1other.bit.resources.licenses.HeadingKind
import com.yet1other.bit.resources.licenses.LicenseComponent
import com.yet1other.bit.resources.licenses.LicenseNotices
import com.yet1other.bit.resources.licenses.LineStyle
import com.yet1other.bit.resources.licenses.NoticeBlock
import com.yet1other.bit.resources.licenses.loadLicenseNotices
import com.yet1other.bit.resources.licenses.noticeBlocks
import com.yet1other.bit.resources.licenses_includes
import com.yet1other.bit.resources.licenses_intro
import com.yet1other.bit.resources.licenses_modules
import com.yet1other.bit.resources.licenses_notice
import com.yet1other.bit.resources.licenses_read_error
import com.yet1other.bit.resources.licenses_versions_vary
import com.yet1other.bit.resources.settings_licenses
import com.yet1other.bit.ui.common.GroupedListDefaults
import com.yet1other.bit.ui.common.GroupedListItem
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsLazyPage
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsNote
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowIcon
import com.yet1other.bit.ui.screens.tab.settings.component.SettingsRowMinHeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * Open-source licenses: one row per component (name; version, license and platforms). A tap opens its full notice
 * in a panel under the row (copyright, NOTICE file, bundled third-party code, modules and the license texts, which
 * stay in English); one is open at a time. The notice is outside the row, so a tap on its text keeps it open and a
 * screen reader reads it a paragraph at a time. The bundled notices are read and split off the main thread, and the
 * page is a lazy list, so a long license is laid out only as it scrolls into view. No network.
 */
@Composable
internal fun LicensesContent(component: LicensesComponent, modifier: Modifier = Modifier) {
    val page by produceState<Result<LicensePage>?>(initialValue = null) {
        value = withContext(Dispatchers.Default) { runCatching { LicensePage(loadLicenseNotices()) } }
    }
    var open by rememberSaveable { mutableStateOf<String?>(null) }

    SettingsLazyPage(
        title = stringResource(Res.string.settings_licenses),
        onBack = component::onBackClicked,
        modifier = modifier,
    ) {
        page?.fold(
            onSuccess = { licenses(it, open, onToggle = { id -> open = if (open == id) null else id }) },
            onFailure = {
                item(key = "error") {
                    SettingsNote(painterResource(Res.drawable.ic_info), stringResource(Res.string.licenses_read_error))
                }
            },
        )
    }
}

/** The notices with every component's blocks worked out ahead, so opening one does no work on the main thread. */
private class LicensePage(notices: LicenseNotices) {
    val components: List<LicenseComponent> = notices.components
    val blocks: Map<String, List<NoticeBlock>> = components.associate { it.id to it.noticeBlocks(notices) }
}

private fun LazyListScope.licenses(page: LicensePage, open: String?, onToggle: (String) -> Unit) {
    item(key = "intro", contentType = "intro") {
        SettingsNote(
            icon = painterResource(Res.drawable.ic_info),
            text = stringResource(Res.string.licenses_intro),
            padding = PaddingValues(start = 16.dp, top = 0.dp, end = 16.dp, bottom = 16.dp),
        )
    }
    // The open notice is one more segment of the group, so the rows and the panel share its corners.
    val count = page.components.size + if (open != null) 1 else 0
    var position = 0
    page.components.forEach { entry ->
        val expanded = open == entry.id
        val rowPosition = position++
        item(key = "row:${entry.id}", contentType = "row") {
            LicenseRow(entry, expanded, rowPosition, count, onClick = { onToggle(entry.id) })
        }
        if (expanded) {
            val panelPosition = position++
            val blocks = page.blocks.getValue(entry.id)
            itemsIndexed(
                items = blocks,
                key = { index, _ -> "notice:${entry.id}:$index" },
                contentType = { _, block -> if (block is NoticeBlock.Heading) "heading" else "line" },
            ) { index, block ->
                NoticeSegment(block, panelPosition, count, first = index == 0, last = index == blocks.lastIndex)
            }
        }
    }
    item(key = "end") { Spacer(Modifier.height(GroupedListDefaults.GroupSpacing)) }
}

@Composable
private fun LicenseRow(entry: LicenseComponent, expanded: Boolean, position: Int, count: Int, onClick: () -> Unit) {
    val state = stringResource(if (expanded) Res.string.common_expanded else Res.string.common_collapsed)
    GroupedListItem(
        index = position,
        count = count,
        onClick = onClick,
        modifier = Modifier
            .padding(top = if (position == 0) 0.dp else GroupedListDefaults.Gap)
            .heightIn(min = SettingsRowMinHeight)
            .semantics { stateDescription = state },
        leadingContent = { SettingsRowIcon(painterResource(Res.drawable.ic_description)) },
        trailingContent = {
            Icon(
                painter = painterResource(if (expanded) Res.drawable.ic_expand_less else Res.drawable.ic_expand_more),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
        },
        supportingContent = { Text(summary(entry)) },
    ) { Text(entry.name) }
}

@Composable
private fun summary(entry: LicenseComponent): String {
    val version = entry.version ?: stringResource(Res.string.licenses_versions_vary)
    return listOf(version, entry.license, entry.platforms.joinToString(", ")).joinToString(" · ")
}

/**
 * One block of an open notice: a slice of the panel under its row (the panel's top corners on the first block, its
 * bottom corners on the last). Each text is selectable on its own, so it can be copied.
 */
@Composable
private fun NoticeSegment(block: NoticeBlock, position: Int, count: Int, first: Boolean, last: Boolean) {
    val shape = segmentShape(position, count, first, last)
    val textStyle = MaterialTheme.typography.bodySmall
    Box(
        Modifier
            .padding(top = if (first) GroupedListDefaults.Gap else 0.dp)
            .fillMaxWidth()
            .background(GroupedListDefaults.rowColor, shape)
            .padding(start = 16.dp, top = if (first) 16.dp else 8.dp, end = 16.dp, bottom = if (last) 16.dp else 0.dp),
    ) {
        when (block) {
            is NoticeBlock.Heading -> Text(
                text = stringResource(
                    when (block.kind) {
                        HeadingKind.Notice -> Res.string.licenses_notice
                        HeadingKind.Includes -> Res.string.licenses_includes
                        HeadingKind.Modules -> Res.string.licenses_modules
                    },
                ),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                modifier = Modifier.padding(top = 4.dp).semantics { heading() },
            )
            is NoticeBlock.Line -> SelectionContainer {
                Text(
                    text = block.text,
                    style = when (block.style) {
                        LineStyle.Plain -> textStyle
                        LineStyle.Strong -> textStyle.copy(fontWeight = FontWeight.Medium)
                        LineStyle.License -> textStyle.copy(fontFamily = FontFamily.Monospace)
                    },
                )
            }
        }
    }
}

/** The corners of segment [position] of [count], kept only on its [first] (top) and [last] (bottom) block. */
private fun segmentShape(position: Int, count: Int, first: Boolean, last: Boolean): Shape {
    val top = if (position == 0) GroupedListDefaults.OuterCorner else GroupedListDefaults.InnerCorner
    val bottom = if (position == count - 1) GroupedListDefaults.OuterCorner else GroupedListDefaults.InnerCorner
    return RoundedCornerShape(
        topStart = if (first) top else 0.dp,
        topEnd = if (first) top else 0.dp,
        bottomStart = if (last) bottom else 0.dp,
        bottomEnd = if (last) bottom else 0.dp,
    )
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
