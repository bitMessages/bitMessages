package com.yet1other.bit.ui.screens.tab.people

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.call.CallReach
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.feature.tab.people.PeopleComponent
import com.yet1other.bit.feature.tab.people.PreviewPeopleComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.call_button_person
import com.yet1other.bit.resources.ic_person
import com.yet1other.bit.resources.ic_qr_code
import com.yet1other.bit.resources.ic_qr_code_scanner
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.resources.people_empty_body
import com.yet1other.bit.resources.people_empty_title
import com.yet1other.bit.resources.people_no_one
import com.yet1other.bit.resources.people_no_one_refresh
import com.yet1other.bit.resources.people_no_results
import com.yet1other.bit.resources.people_open_profile
import com.yet1other.bit.resources.people_scan_qr
import com.yet1other.bit.resources.people_section_favorites
import com.yet1other.bit.resources.people_section_in_area
import com.yet1other.bit.resources.people_section_in_area_empty
import com.yet1other.bit.resources.people_section_in_area_label
import com.yet1other.bit.resources.people_section_recent
import com.yet1other.bit.resources.people_section_results
import com.yet1other.bit.resources.people_section_verified
import com.yet1other.bit.resources.settings_my_qr
import com.yet1other.bit.resources.tab_people
import com.yet1other.bit.ui.common.AppSearchBarDefaults
import com.yet1other.bit.ui.common.CallReachButton
import com.yet1other.bit.ui.common.EmptyPage
import com.yet1other.bit.ui.common.EmptyState
import com.yet1other.bit.ui.common.LocalFloatingBarInsets
import com.yet1other.bit.ui.common.SectionHeader
import com.yet1other.bit.ui.common.isLargeText
import com.yet1other.bit.ui.common.peerNameSpoken
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.call.start.StartCallSheet
import com.yet1other.bit.ui.screens.tab.chats.component.rowAnimation
import com.yet1other.bit.ui.screens.tab.main.TabHeading
import com.yet1other.bit.ui.screens.tab.main.search.LocalSearchInTopRow
import com.yet1other.bit.ui.screens.tab.main.search.SearchList
import com.yet1other.bit.ui.screens.tab.main.search.TopRowSearch
import com.yet1other.bit.ui.screens.tab.people.component.PersonRow
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * C6 People: the search bar, the My QR code / Scan QR code button group and the people in sections (In this area now,
 * Favorites, Verified, Recently seen, or the search results). Pull down scans the area again when the Model allows it.
 * "No people yet" replaces the search and the sections. [selected] is the person whose profile is open in the other
 * pane.
 *
 * [search] (N3 v3) is this tab's search. While it is open the list switches to its search state in place ([SearchList])
 * and the QR buttons fade out; with the floating bar the list starts 8 dp under the status bar, on the rail the search
 * widens in the top row.
 */
@Composable
fun PeopleContent(
    component: PeopleComponent,
    modifier: Modifier = Modifier,
    selected: ChatId? = null,
    search: SearchComponent? = null,
) {
    val model by component.model.subscribeAsState()
    val callSlot by component.callSlot.subscribeAsState()
    val searching = search?.model?.subscribeAsState()?.value?.active == true
    val searchInTopRow = LocalSearchInTopRow.current
    val motion = rememberAppMotion()
    val layoutDirection = LocalLayoutDirection.current
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = model.refreshing,
            onRefresh = component::onRefresh,
            modifier =
                Modifier.fillMaxSize()
                    .padding(
                        start = padding.calculateStartPadding(layoutDirection),
                        end = padding.calculateEndPadding(layoutDirection),
                        top = padding.calculateTopPadding(),
                    ),
            enabled = model.canRefresh,
        ) {
            TabHeading(stringResource(Res.string.tab_people))
            val systemBottom = padding.calculateBottomPadding()
            val below = LocalFloatingBarInsets.current.room + AppTokens.Spacing.space200
            val topRowSearch = search?.takeIf { searchInTopRow }
            // Held above the cross-fade: the list leaves composition while search is open, and coming back must land
            // where the person was, not at the top (PR #7 review, minor 10).
            val listState = rememberLazyListState()
            AnimatedContent(
                targetState = searching,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = { motion.fadeEnter() togetherWith motion.fadeExit() },
                label = "people-search",
            ) { inSearch ->
                if (inSearch && search != null) {
                    var topRow by remember { mutableIntStateOf(0) }
                    Column(Modifier.fillMaxSize()) {
                        topRowSearch?.let {
                            TopRowSearch(
                                it,
                                Modifier.onSizeChanged { size -> topRow = size.height }
                                    .padding(AppSearchBarDefaults.OuterPadding),
                            )
                        }
                        SearchList(
                            component = search,
                            contentPadding = PaddingValues(bottom = systemBottom),
                            above = if (topRowSearch != null) 0.dp else AppTokens.Spacing.space100,
                            below = below,
                            aboveList = with(LocalDensity.current) { topRow.toDp() },
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    PeopleList(model, selected, component, topRowSearch, listState, systemBottom, below)
                }
            }
        }
    }
    StartCallSheet(callSlot.child?.instance)
}

/** The People list: the QR buttons, then the sections or "No people yet". */
@Composable
private fun PeopleList(
    model: PeopleComponent.Model,
    selected: ChatId?,
    component: PeopleComponent,
    topRowSearch: SearchComponent?,
    listState: LazyListState,
    systemBottom: Dp,
    below: Dp,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(bottom = systemBottom + below),
    ) {
        if (model.empty) {
            item(key = "empty", contentType = "empty") {
                EmptyPage(
                    above = 0.dp,
                    below = below,
                    before = {
                        topRowSearch?.let { TopRowSearch(it, Modifier.padding(AppSearchBarDefaults.OuterPadding)) }
                        PeopleQrButtons(model, component)
                    },
                ) {
                    EmptyState(
                        title = stringResource(Res.string.people_empty_title),
                        icon = painterResource(Res.drawable.ic_person),
                        body = stringResource(Res.string.people_empty_body),
                    )
                }
            }
            return@LazyColumn
        }
        // The rail has no floating bar: the search circle sits alone at the right of the top row.
        topRowSearch?.let { search ->
            item(key = "search", contentType = "search") {
                TopRowSearch(search, Modifier.padding(AppSearchBarDefaults.OuterPadding))
            }
        }
        if (model.canShowMyQrCode || model.canScanQrCode) {
            item(key = "qr", contentType = "qr") {
                PeopleQrButtons(model, component)
            }
        }
        peopleSections(model, selected, component)
    }
}

/** Only what the domain can do; nothing until then. */
@Composable
private fun PeopleQrButtons(model: PeopleComponent.Model, component: PeopleComponent) {
    if (!model.canShowMyQrCode && !model.canScanQrCode) return
    QrButtons(
        onMyQrCode = if (model.canShowMyQrCode) component::onMyQrCodeClicked else null,
        onScan = if (model.canScanQrCode) component::onScanQrCodeClicked else null,
    )
}

private fun LazyListScope.peopleSections(
    model: PeopleComponent.Model,
    selected: ChatId?,
    component: PeopleComponent,
) {
    model.sections.forEach { section ->
        item(key = "s-${section.kind.name}", contentType = "header") {
            PeopleSectionHeader(section, model.query)
        }
        if (section.people.isEmpty()) {
            item(key = "n-${section.kind.name}", contentType = "note") {
                when (section.kind) {
                    PeopleComponent.SectionKind.Results ->
                        PeopleNote(stringResource(Res.string.people_no_results, model.query), icon = null)
                    else ->
                        PeopleNote(
                            text =
                                stringResource(
                                    if (model.canRefresh) Res.string.people_no_one_refresh
                                    else Res.string.people_no_one,
                                ),
                            icon = Res.drawable.ic_radar,
                        )
                }
            }
        }
        items(section.people, key = { "p-${section.kind.name}-${it.chat.value}" }, contentType = { "person" }) { person
            ->
            val highlighted = person.chat == selected
            Row(
                modifier =
                    rowAnimation()
                        .background(
                            if (highlighted) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surface,
                        ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PersonRow(
                    person = person,
                    onClick = { component.onPersonClicked(person.chat) },
                    modifier = Modifier.weight(1f),
                    onClickLabel = stringResource(Res.string.people_open_profile),
                    highlighted = highlighted,
                )
                if (person.call != CallReach.Off)
                    CallReachButton(
                        reach = person.call,
                        description = stringResource(Res.string.call_button_person, peerNameSpoken(person.name)),
                        onClick = { component.onCallClicked(person.chat) },
                        modifier = Modifier.padding(end = AppTokens.Spacing.space100),
                        elevated = false,
                    )
            }
        }
    }
}

/** "In this area now · 4" (read "In this area now, 4"), Favorites, Verified, Recently seen, "Results for “sa”". */
@Composable
internal fun PeopleSectionHeader(section: PeopleComponent.Section, query: String) {
    when (section.kind) {
        PeopleComponent.SectionKind.InArea -> InAreaHeader(section.people.size)
        PeopleComponent.SectionKind.Favorites -> PeopleHeader(stringResource(Res.string.people_section_favorites))
        PeopleComponent.SectionKind.Verified -> PeopleHeader(stringResource(Res.string.people_section_verified))
        PeopleComponent.SectionKind.RecentlySeen -> PeopleHeader(stringResource(Res.string.people_section_recent))
        PeopleComponent.SectionKind.Results -> PeopleHeader(stringResource(Res.string.people_section_results, query))
    }
}

/** "In this area now · 4", read "In this area now, 4"; "In this area now" when no one is here. */
@Composable
internal fun InAreaHeader(count: Int) {
    if (count > 0) {
        PeopleHeader(
            text = stringResource(Res.string.people_section_in_area, count),
            label = stringResource(Res.string.people_section_in_area_label, count),
        )
    } else {
        PeopleHeader(stringResource(Res.string.people_section_in_area_empty))
    }
}

/** A section heading over people (16 dp above, 8 below); [label] is what screen readers hear. */
@Composable
internal fun PeopleHeader(text: String, label: String = text) {
    SectionHeader(
        text = text,
        modifier = Modifier.padding(top = AppTokens.Spacing.space100).semantics { contentDescription = label },
    )
}

/** A note in place of an empty section: "No one in this area now. Pull down to search again." */
@Composable
internal fun PeopleNote(text: String, icon: DrawableResource?) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = AppTokens.Spacing.space700)
                .padding(horizontal = AppTokens.Spacing.space200, vertical = AppTokens.Spacing.space100),
        horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space200),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
        }
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
    }
}

/**
 * The standard button group with two tonal medium buttons (not toggles). A pressed button widens and its neighbour
 * gives way (the motion scheme's spring). At large text sizes the buttons stack at full width instead.
 */
@Composable
private fun QrButtons(onMyQrCode: (() -> Unit)?, onScan: (() -> Unit)?) {
    val myQr = stringResource(Res.string.settings_my_qr)
    val scan = stringResource(Res.string.people_scan_qr)
    val buttons = buildList {
        if (onMyQrCode != null) add(QrButton(myQr, Res.drawable.ic_qr_code, onMyQrCode))
        if (onScan != null) add(QrButton(scan, Res.drawable.ic_qr_code_scanner, onScan))
    }
    val padding =
        Modifier.padding(
            start = AppTokens.Spacing.space200,
            end = AppTokens.Spacing.space200,
            bottom = AppTokens.Spacing.space100,
        )
    if (isLargeText) {
        Column(
            modifier = padding.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space100),
        ) {
            buttons.forEach { button -> QrButtonContent(button, Modifier.fillMaxWidth(), interactionSource = null) }
        }
        return
    }
    Box(modifier = padding.fillMaxWidth(), contentAlignment = Alignment.Center) {
        ButtonGroup(overflowIndicator = { menuState -> ButtonGroupDefaults.OverflowIndicator(menuState) }) {
            buttons.forEach { button ->
                customItem(
                    buttonGroupContent = {
                        val interactions = remember { MutableInteractionSource() }
                        QrButtonContent(button, Modifier.animateWidth(interactions), interactions)
                    },
                    menuContent = { menuState ->
                        DropdownMenuItem(
                            text = { Text(button.label) },
                            onClick = {
                                menuState.dismiss()
                                button.onClick()
                            },
                            leadingIcon = { Icon(painterResource(button.icon), contentDescription = null) },
                        )
                    },
                )
            }
        }
    }
}

private class QrButton(val label: String, val icon: DrawableResource, val onClick: () -> Unit)

@Composable
private fun QrButtonContent(button: QrButton, modifier: Modifier, interactionSource: MutableInteractionSource?) {
    val height = ButtonDefaults.MediumContainerHeight
    FilledTonalButton(
        onClick = button.onClick,
        shapes = ButtonDefaults.shapesFor(height),
        modifier = modifier.heightIn(min = height),
        contentPadding = ButtonDefaults.contentPaddingFor(height),
        interactionSource = interactionSource,
    ) {
        Icon(
            painter = painterResource(button.icon),
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)),
        )
        Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
        Text(button.label, style = ButtonDefaults.textStyleFor(height))
    }
}

@Preview
@Composable
private fun PeopleLightPreview() {
    AppTheme(darkTheme = false) { PeopleContent(PreviewPeopleComponent()) }
}

@Preview
@Composable
private fun PeopleDarkPreview() {
    AppTheme(darkTheme = true) { PeopleContent(PreviewPeopleComponent()) }
}

@Preview
@Composable
private fun PeopleSearchPreview() {
    AppTheme(darkTheme = false) { PeopleContent(PreviewPeopleComponent(PreviewPeopleComponent.State.Search)) }
}

@Preview
@Composable
private fun PeopleNoPeersDarkPreview() {
    AppTheme(darkTheme = true) { PeopleContent(PreviewPeopleComponent(PreviewPeopleComponent.State.NoPeers)) }
}

@Preview
@Composable
private fun PeopleEmptyPreview() {
    AppTheme(darkTheme = false) { PeopleContent(PreviewPeopleComponent(PreviewPeopleComponent.State.Empty)) }
}

@Preview
@Composable
private fun PeopleEmptyDarkPreview() {
    AppTheme(darkTheme = true) { PeopleContent(PreviewPeopleComponent(PreviewPeopleComponent.State.Empty)) }
}

@Preview(widthDp = 320, heightDp = 568, fontScale = 2f)
@Composable
private fun PeopleEmptySmallLargeTextPreview() {
    AppTheme(darkTheme = false) { PeopleContent(PreviewPeopleComponent(PreviewPeopleComponent.State.Empty)) }
}
