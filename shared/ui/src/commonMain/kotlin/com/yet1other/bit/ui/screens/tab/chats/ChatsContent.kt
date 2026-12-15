package com.yet1other.bit.ui.screens.tab.chats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.tab.chats.ChatsComponent
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Bluetooth
import com.yet1other.bit.feature.tab.chats.ChatsComponent.ChatAction
import com.yet1other.bit.feature.tab.chats.ChatsComponent.FabAction
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Model
import com.yet1other.bit.feature.tab.chats.ChatsComponent.SectionKind
import com.yet1other.bit.feature.tab.chats.PreviewChatsComponent
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.resources.assistant_name
import com.yet1other.bit.resources.assistant_on_this_phone
import com.yet1other.bit.resources.assistant_row_description
import com.yet1other.bit.resources.assistant_row_preparing
import com.yet1other.bit.resources.assistant_row_unavailable
import com.yet1other.bit.ui.screens.assistant.component.AssistantAvatar
import com.yet1other.bit.ui.screens.assistant.modelName
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.action_open_location
import com.yet1other.bit.resources.common_collapsed
import com.yet1other.bit.resources.common_expanded
import com.yet1other.bit.resources.home_action_archive
import com.yet1other.bit.resources.home_action_delete
import com.yet1other.bit.resources.home_action_mute
import com.yet1other.bit.resources.home_action_open
import com.yet1other.bit.resources.home_action_pin
import com.yet1other.bit.resources.home_action_select
import com.yet1other.bit.resources.home_action_unmute
import com.yet1other.bit.resources.home_action_unpin
import com.yet1other.bit.resources.home_action_unselect
import com.yet1other.bit.resources.home_archived
import com.yet1other.bit.resources.home_archived_label
import com.yet1other.bit.resources.home_bt_denied_action
import com.yet1other.bit.resources.home_bt_denied_body
import com.yet1other.bit.resources.home_bt_denied_title
import com.yet1other.bit.resources.home_bt_off_action
import com.yet1other.bit.resources.home_bt_off_body
import com.yet1other.bit.resources.home_bt_off_title
import com.yet1other.bit.resources.home_cancel_selection
import com.yet1other.bit.resources.home_chip_bluetooth_not_allowed
import com.yet1other.bit.resources.home_chip_bluetooth_off
import com.yet1other.bit.resources.home_chip_bluetooth_on
import com.yet1other.bit.resources.home_chip_in_area
import com.yet1other.bit.resources.home_chip_location_off
import com.yet1other.bit.resources.home_chip_no_peers
import com.yet1other.bit.resources.home_empty_body
import com.yet1other.bit.resources.home_empty_open_live
import com.yet1other.bit.resources.home_empty_peers
import com.yet1other.bit.resources.home_empty_peers_fab
import com.yet1other.bit.resources.home_empty_title
import com.yet1other.bit.resources.home_fab
import com.yet1other.bit.resources.home_fab_close
import com.yet1other.bit.resources.home_fab_new_chat
import com.yet1other.bit.resources.home_fab_new_group
import com.yet1other.bit.resources.home_fab_scan
import com.yet1other.bit.resources.home_live_area
import com.yet1other.bit.resources.home_live_area_label
import com.yet1other.bit.resources.home_live_area_sub
import com.yet1other.bit.resources.home_location_off_body
import com.yet1other.bit.resources.home_location_off_title
import com.yet1other.bit.resources.home_no_results_body
import com.yet1other.bit.resources.home_no_results_title
import com.yet1other.bit.resources.home_section_count
import com.yet1other.bit.resources.home_section_groups
import com.yet1other.bit.resources.home_section_pinned
import com.yet1other.bit.resources.home_section_private
import com.yet1other.bit.resources.home_section_recent
import com.yet1other.bit.resources.home_selected
import com.yet1other.bit.resources.home_snackbar_deleted
import com.yet1other.bit.resources.home_snackbar_left_area
import com.yet1other.bit.resources.home_snackbar_undo
import com.yet1other.bit.resources.ic_add
import com.yet1other.bit.resources.ic_archive
import com.yet1other.bit.resources.ic_bluetooth
import com.yet1other.bit.resources.ic_bluetooth_disabled
import com.yet1other.bit.resources.ic_chat
import com.yet1other.bit.resources.ic_chevron_right
import com.yet1other.bit.resources.ic_close
import com.yet1other.bit.resources.ic_delete
import com.yet1other.bit.resources.ic_expand_less
import com.yet1other.bit.resources.ic_expand_more
import com.yet1other.bit.resources.ic_group
import com.yet1other.bit.resources.ic_location_off
import com.yet1other.bit.resources.ic_notifications_off
import com.yet1other.bit.resources.ic_public
import com.yet1other.bit.resources.ic_push_pin
import com.yet1other.bit.resources.ic_qr_code_scanner
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.resources.ic_search
import com.yet1other.bit.resources.tab_chats
import com.yet1other.bit.ui.common.AppMotion
import com.yet1other.bit.ui.common.AppSearchBarDefaults
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.EmptyState
import com.yet1other.bit.ui.common.EmptyStateDefaults
import com.yet1other.bit.ui.common.LocalFloatingBarInsets
import com.yet1other.bit.ui.common.NetworkChip
import com.yet1other.bit.ui.common.SectionHeader
import com.yet1other.bit.ui.common.frostedBar
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.tab.chats.component.ChatRow
import com.yet1other.bit.ui.screens.tab.chats.component.SwipeAction
import com.yet1other.bit.ui.screens.tab.chats.component.rowAnimation
import com.yet1other.bit.ui.screens.tab.chats.page.archive.ArchiveContent
import com.yet1other.bit.ui.screens.tab.chats.sheet.network.NetworkSheet
import com.yet1other.bit.ui.screens.tab.main.TabHeading
import com.yet1other.bit.ui.screens.tab.main.search.LocalSearchInTopRow
import com.yet1other.bit.ui.screens.tab.main.search.SearchList
import com.yet1other.bit.ui.screens.tab.main.search.TopRowSearch
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * C2 Home, the Chats tab's list: the search bar with the network chip (it slides away while the list scrolls
 * down and comes back on the way up, at the top or when it takes focus), the Bluetooth card when the mesh cannot
 * run, the Live area row, the chats in sections, the Archived row, the FAB menu and the snackbars. Long press
 * starts the selection; its bar takes the search bar's place. The Archived page slides over the list (shared axis
 * X; a short fade with reduce motion) and the network details open as a sheet.
 *
 * [selected] is the chat open in the other pane (two panes): its row is marked and shows no unread badge.
 *
 * [search] (N3 v3) is this tab's search. While it is open the list switches to its search state in place
 * ([SearchList]), the network chip and the New chat button fade out and, with the floating bar, the top row goes
 * and the list starts 8 dp under the status bar. On the rail the top row keeps the search, which widens there.
 */
@Composable
fun ChatsContent(
    component: ChatsComponent,
    modifier: Modifier = Modifier,
    selected: ChatId? = null,
    search: SearchComponent? = null,
) {
    val pageSlot by component.pageSlot.subscribeAsState()
    val sheetSlot by component.sheetSlot.subscribeAsState()
    val motion = rememberAppMotion()
    val axisOffset = with(LocalDensity.current) { SharedAxisOffset.roundToPx() }
    val listState = rememberLazyListState()

    AnimatedContent(
        targetState = pageSlot.child?.instance,
        modifier = modifier.fillMaxSize(),
        transitionSpec = { sharedAxisX(motion, axisOffset, forward = targetState != null) },
        contentKey = { page -> if (page == null) "home" else "archive" },
        label = "home-page",
    ) { page ->
        when (page) {
            null -> HomeScreen(component = component, selected = selected, listState = listState, search = search)
            is ChatsComponent.Page.Archive -> ArchiveContent(page.component, selected = selected)
        }
    }

    sheetSlot.child?.instance?.let { sheet ->
        when (sheet) {
            is ChatsComponent.Sheet.Network ->
                NetworkSheet(sheet.component, onDismissRequest = component::onSheetDismissed)
        }
    }
}

/** Material shared axis X: the page moves 30 dp and cross-fades; with reduce motion only the fade is left. */
private fun AnimatedContentTransitionScope<*>.sharedAxisX(
    motion: AppMotion,
    offsetPx: Int,
    forward: Boolean,
): ContentTransform {
    val enterFrom = if (forward) offsetPx else -offsetPx
    return (slideInHorizontally(motion.defaultSpatial()) { enterFrom } + fadeIn(motion.defaultEffects()))
        .togetherWith(slideOutHorizontally(motion.defaultSpatial()) { -enterFrom } + fadeOut(motion.defaultEffects()))
}

private val SharedAxisOffset = 30.dp

/** Room under the last row for the FAB (56 dp) and its 16 dp margin. */
private val FabRoom = 88.dp

@Composable
private fun HomeScreen(
    component: ChatsComponent,
    selected: ChatId?,
    listState: LazyListState,
    search: SearchComponent?,
) {
    val model by component.model.subscribeAsState()
    val searching = search?.model?.subscribeAsState()?.value?.active == true
    val searchInTopRow = LocalSearchInTopRow.current
    val motion = rememberAppMotion()
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarEffect(model.snackbar, snackbarHostState, component)

    val selecting = model.selection != null
    val showFab = model.fab.isNotEmpty() && !selecting && !searching
    var fabExpanded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(showFab) { if (!showFab) fabExpanded = false }

    // The top row stays on screen while the list scrolls (N6 changelog, Dec 11); only the tab bar hides.
    val barHeight = remember { mutableIntStateOf(0) }

    // Telegram-style frosted header: the list scrolls under the status bar and the search bar, blurred.
    val hazeState = rememberHazeState()
    val barInsets = LocalFloatingBarInsets.current
    val bandColor = if (selecting) colors.surfaceContainer else colors.surface

    Scaffold(
        containerColor = colors.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        val top = padding.calculateTopPadding()
        val bottom = padding.calculateBottomPadding()
        val barHeightDp = with(density) { barHeight.intValue.toDp() }
        Box(
            Modifier
                .fillMaxSize()
                .padding(
                    start = padding.calculateStartPadding(layoutDirection),
                    end = padding.calculateEndPadding(layoutDirection),
                ),
        ) {
            TabHeading(stringResource(Res.string.tab_chats))
            AnimatedContent(
                targetState = searching,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = { motion.fadeEnter() togetherWith motion.fadeExit() },
                label = "home-search",
            ) { inSearch ->
                if (inSearch && search != null) {
                    SearchList(
                        component = search,
                        contentPadding = PaddingValues(
                            top = top + barHeightDp + if (searchInTopRow) 0.dp else AppTokens.Spacing.space100,
                            bottom = bottom + barInsets.room + AppTokens.Spacing.space200,
                        ),
                        modifier = Modifier.fillMaxSize().hazeSource(hazeState),
                    )
                } else {
                    HomeList(
                        model = model,
                        component = component,
                        selected = selected,
                        state = listState,
                        contentPadding = PaddingValues(
                            top = top + barHeightDp,
                            bottom = bottom + barInsets.room + if (showFab) FabRoom else AppTokens.Spacing.space200,
                        ),
                        modifier = Modifier.fillMaxSize().hazeSource(hazeState),
                    )
                }
            }
            // The frosted band covers the status bar and the top row; the list scrolls under both.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(top + barHeightDp)
                    .frostedBar(hazeState, bandColor)
                    .clearAndSetSemantics { },
            )
            Box(
                Modifier
                    .padding(top = top)
                    .onSizeChanged { barHeight.intValue = it.height }
                    .semantics {
                        isTraversalGroup = true
                        traversalIndex = -0.5f
                    },
            ) {
                val selection = model.selection
                if (selection != null) {
                    SelectionBar(model, selection, component)
                } else {
                    // With the floating bar, search lives there: the top row (the chip) goes while it is open.
                    AnimatedVisibility(
                        visible = !searching || searchInTopRow,
                        enter = fadeIn(motion.fastEffects()) + expandVertically(motion.defaultSpatial()),
                        exit = fadeOut(motion.fastEffects()) + shrinkVertically(motion.defaultSpatial()),
                    ) {
                        HomeTopRow(model, component, search.takeIf { searchInTopRow }, searching)
                    }
                }
            }
            if (fabExpanded) {
                // A tap outside closes the menu; screen readers use the toggle or the menu's Close action.
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(interactionSource = null, indication = null) { fabExpanded = false }
                        .clearAndSetSemantics { },
                )
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottom + barInsets.current + if (showFab) FabRoom else 0.dp)
                    .semantics { traversalIndex = 1f },
                snackbar = { data -> Snackbar(data, modifier = Modifier.padding(AppTokens.Spacing.space200)) },
            )
            if (showFab) {
                HomeFab(
                    actions = model.fab,
                    expanded = fabExpanded,
                    onExpandedChange = { fabExpanded = it },
                    onAction = component::onFabActionClicked,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        // 16 dp above the floating bar, and down with it when it hides (design N6).
                        .padding(bottom = bottom + barInsets.current)
                        .semantics {
                            isTraversalGroup = true
                            traversalIndex = 1f
                        },
                )
            }
        }
    }
}

@Composable
private fun HomeList(
    model: Model,
    component: ChatsComponent,
    selected: ChatId?,
    state: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    LazyColumn(state = state, modifier = modifier, contentPadding = contentPadding) {
        if (model.network.bluetooth != Bluetooth.On) {
            item(key = "bluetooth", contentType = "bluetooth") {
                BluetoothCard(model.network.bluetooth, onAction = component::onBluetoothActionClicked)
            }
        }
        model.liveArea?.let { live ->
            item(key = "live", contentType = "live") {
                LiveAreaRow(live, onClick = component::onLiveAreaClicked)
            }
        }
        model.assistant?.let { assistant ->
            item(key = "assistant", contentType = "assistant") {
                AssistantRow(assistant, onClick = component::onAssistantClicked)
            }
        }
        model.empty?.let { empty ->
            item(key = "empty", contentType = "empty") {
                Box(
                    Modifier.fillParentMaxWidth().fillParentMaxHeight(EmptyHeightFraction),
                    contentAlignment = Alignment.Center,
                ) {
                    HomeEmpty(empty, model, component)
                }
            }
        }
        model.sections.forEach { section ->
            item(key = "s-${section.kind.name}", contentType = "header") {
                HomeSectionHeader(section, onToggle = { component.onSectionClicked(section.kind) })
            }
            items(section.rows, key = { "r-${it.id.value}" }, contentType = { "row" }) { row ->
                HomeRow(row, model, selected, component, rowAnimation())
            }
        }
        model.archived?.let { count ->
            item(key = "archived", contentType = "archived") {
                ArchivedRow(count, onClick = component::onArchivedClicked)
            }
        }
    }
}

/** The empty state takes most of the viewport, so it sits in the middle of the free space. */
private const val EmptyHeightFraction = 0.7f

/**
 * N3 top row: the network chip on the left. With the floating bar that is all, since search is in the bar; on the
 * rail the search circle sits on the right and widens across the row while open, the chip gone.
 */
@Composable
private fun HomeTopRow(model: Model, component: ChatsComponent, search: SearchComponent?, searching: Boolean) {
    val chip = model.network
    val colors = MaterialTheme.colorScheme
    val error = chip.bluetooth != Bluetooth.On
    Row(
        modifier = Modifier.fillMaxWidth().padding(AppSearchBarDefaults.OuterPadding),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!searching) {
            NetworkChip(
                icon = painterResource(
                    when (chip.bluetooth) {
                        Bluetooth.On -> Res.drawable.ic_radar
                        Bluetooth.Off, Bluetooth.NotAllowed -> Res.drawable.ic_bluetooth_disabled
                        Bluetooth.LocationOff -> Res.drawable.ic_location_off
                    },
                ),
                contentDescription = chipLabel(chip),
                onClick = component::onNetworkClicked,
                count = if (error) null else chip.inArea?.toString(),
                iconTint = if (error) colors.error else colors.onSurfaceVariant,
                glass = true,
            )
        }
        if (search != null) TopRowSearch(search, Modifier.weight(1f))
    }
}

/** "12 peers in this area. Bluetooth mesh on." or "Bluetooth is off." */
@Composable
private fun chipLabel(chip: ChatsComponent.NetworkChip): String {
    val inArea = chip.inArea
    return when (chip.bluetooth) {
        Bluetooth.On -> when {
            inArea == null -> stringResource(Res.string.home_chip_bluetooth_on)
            inArea == 0 -> stringResource(Res.string.home_chip_no_peers)
            else -> pluralStringResource(Res.plurals.home_chip_in_area, inArea, inArea)
        }
        Bluetooth.Off -> stringResource(Res.string.home_chip_bluetooth_off)
        Bluetooth.NotAllowed -> stringResource(Res.string.home_chip_bluetooth_not_allowed)
        Bluetooth.LocationOff -> stringResource(Res.string.home_chip_location_off)
    }
}

/** 64 dp on surface-container: Cancel, "2 selected" (a heading, announced when it changes) and the actions. */
@Composable
private fun SelectionBar(model: Model, selection: ChatsComponent.Selection, component: ChatsComponent) {
    val colors = MaterialTheme.colorScheme
    val count = selection.ids.size
    val rows = model.sections.flatMap { it.rows }.filter { it.id in selection.ids }
    val allPinned = rows.isNotEmpty() && rows.all { it.pinned }
    val allMuted = rows.isNotEmpty() && rows.all { it.muted }
    Row(
        // No fill of its own: the frosted band behind it carries the surface-container tint.
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AppTokens.Spacing.space800)
            .padding(horizontal = AppTokens.Spacing.space100),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircleIconButton(
            painter = painterResource(Res.drawable.ic_close),
            contentDescription = stringResource(Res.string.home_cancel_selection),
            onClick = component::onSelectionCancelled,
            elevated = false,
        )
        Text(
            text = pluralStringResource(Res.plurals.home_selected, count, count),
            style = MaterialTheme.typography.titleLarge,
            color = colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = AppTokens.Spacing.space100)
                .semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
        )
        ChatAction.entries.filter { it in model.actions }.forEach { action ->
            CircleIconButton(
                painter = painterResource(action.icon),
                contentDescription = action.label(pinned = allPinned, muted = allMuted),
                onClick = { component.onSelectionAction(action) },
                elevated = false,
            )
        }
    }
}

/** The filled card above the list while the mesh cannot run: Bluetooth off, not allowed, or location off. */
@Composable
private fun BluetoothCard(bluetooth: Bluetooth, onAction: () -> Unit) {
    val card = when (bluetooth) {
        Bluetooth.On -> return
        Bluetooth.Off -> CardText(
            icon = Res.drawable.ic_bluetooth_disabled,
            title = Res.string.home_bt_off_title,
            body = Res.string.home_bt_off_body,
            action = Res.string.home_bt_off_action,
            actionIcon = Res.drawable.ic_bluetooth,
        )
        Bluetooth.NotAllowed -> CardText(
            icon = Res.drawable.ic_bluetooth_disabled,
            title = Res.string.home_bt_denied_title,
            body = Res.string.home_bt_denied_body,
            action = Res.string.home_bt_denied_action,
            actionIcon = Res.drawable.ic_bluetooth,
        )
        Bluetooth.LocationOff -> CardText(
            icon = Res.drawable.ic_location_off,
            title = Res.string.home_location_off_title,
            body = Res.string.home_location_off_body,
            action = Res.string.action_open_location,
            actionIcon = null,
        )
    }
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = AppTokens.Spacing.space200,
                end = AppTokens.Spacing.space200,
                top = AppTokens.Spacing.space50,
                bottom = AppTokens.Spacing.space100,
            ),
    ) {
        Row(
            modifier = Modifier.padding(AppTokens.Spacing.space200),
            horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space150),
        ) {
            Icon(
                painter = painterResource(card.icon),
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space50),
            ) {
                Column(
                    modifier = Modifier.semantics(mergeDescendants = true) { },
                    verticalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space50),
                ) {
                    Text(stringResource(card.title), style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
                    Text(
                        stringResource(card.body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = onAction,
                    modifier = Modifier.padding(top = AppTokens.Spacing.space100),
                    contentPadding = ButtonDefaults.SmallContentPadding,
                ) {
                    if (card.actionIcon != null) {
                        Icon(
                            painter = painterResource(card.actionIcon),
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.SmallIconSize),
                        )
                        Text(stringResource(card.action), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                    } else {
                        Text(stringResource(card.action))
                    }
                }
            }
        }
    }
}

private class CardText(
    val icon: DrawableResource,
    val title: StringResource,
    val body: StringResource,
    val action: StringResource,
    val actionIcon: DrawableResource?,
)

/** "Live area · 12 in this area · Public": the public chat of everyone in range. */
@Composable
private fun LiveAreaRow(live: ChatsComponent.LiveArea, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = pluralStringResource(Res.plurals.home_live_area_label, live.inArea, live.inArea)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = label }
            .heightIn(min = AppTokens.Spacing.space800)
            .padding(horizontal = AppTokens.Spacing.space200, vertical = AppTokens.Spacing.space100),
        horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space200),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(AvatarSize.Medium).clip(CircleShape).background(colors.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(Res.drawable.ic_public),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.home_live_area),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
            )
            Text(
                text = pluralStringResource(Res.plurals.home_live_area_sub, live.inArea, live.inArea),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
        Icon(
            painter = painterResource(Res.drawable.ic_chevron_right),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.icon),
        )
    }
}

/** "Assistant · Gemini Nano · on this phone": the chat with the phone's built-in model (ADR-050). */
@Composable
private fun AssistantRow(row: ChatsComponent.AssistantRow, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val subtitle = when (row.status) {
        ChatsComponent.AssistantStatus.Ready -> stringResource(Res.string.assistant_on_this_phone, modelName(row.model))
        ChatsComponent.AssistantStatus.Preparing -> stringResource(Res.string.assistant_row_preparing)
        ChatsComponent.AssistantStatus.Unavailable -> stringResource(Res.string.assistant_row_unavailable)
    }
    val label = stringResource(Res.string.assistant_row_description, subtitle)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = label }
            .heightIn(min = AppTokens.Spacing.space800)
            .padding(horizontal = AppTokens.Spacing.space200, vertical = AppTokens.Spacing.space100),
        horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space200),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AssistantAvatar(size = AvatarSize.Medium)
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.assistant_name),
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
        Icon(
            painter = painterResource(Res.drawable.ic_chevron_right),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.icon),
        )
    }
}

/**
 * A 48 dp section title. The collapsible one ("Recent / Out of range") shows its count and a chevron and reads
 * "Recent / Out of range, 1 chat" with the expanded state.
 */
@Composable
private fun HomeSectionHeader(section: ChatsComponent.Section, onToggle: () -> Unit) {
    val title = stringResource(section.kind.title)
    if (!section.collapsible) {
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = AppTokens.Size.touchTarget),
            contentAlignment = Alignment.CenterStart,
        ) {
            SectionHeader(title)
        }
        return
    }
    val colors = MaterialTheme.colorScheme
    val count = pluralStringResource(Res.plurals.home_section_count, section.count, section.count)
    val state = stringResource(if (section.expanded) Res.string.common_expanded else Res.string.common_collapsed)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AppTokens.Size.touchTarget)
            .clickable(role = Role.Button, onClick = onToggle)
            .clearAndSetSemantics {
                heading()
                contentDescription = "$title, $count"
                stateDescription = state
            }
            .padding(horizontal = AppTokens.Spacing.space200),
        horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space100),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(text = section.count.toString(), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Icon(
            painter = painterResource(if (section.expanded) Res.drawable.ic_expand_less else Res.drawable.ic_expand_more),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.iconMedium),
        )
    }
}

private val SectionKind.title: StringResource
    get() = when (this) {
        SectionKind.Pinned -> Res.string.home_section_pinned
        SectionKind.Private -> Res.string.home_section_private
        SectionKind.LocalGroups -> Res.string.home_section_groups
        SectionKind.Recent -> Res.string.home_section_recent
    }

@Composable
private fun HomeRow(
    row: ChatsComponent.Row,
    model: Model,
    selected: ChatId?,
    component: ChatsComponent,
    modifier: Modifier = Modifier,
) {
    val selecting = model.selection != null
    val checked = model.selection?.ids?.contains(row.id) == true
    val canSelect = !selecting && model.actions.isNotEmpty()
    val pinLabel = ChatAction.Pin.label(pinned = row.pinned, muted = row.muted)
    val archiveLabel = ChatAction.Archive.label(pinned = row.pinned, muted = row.muted)
    val actionLabels = ChatAction.entries.filter { it in model.actions }
        .associateWith { it.label(pinned = row.pinned, muted = row.muted) }
    ChatRow(
        row = row,
        onClick = { component.onChatClicked(row.id) },
        modifier = modifier,
        onClickLabel = stringResource(
            when {
                !selecting -> Res.string.home_action_open
                checked -> Res.string.home_action_unselect
                else -> Res.string.home_action_select
            },
        ),
        onLongClick = if (canSelect) ({ component.onChatLongClicked(row.id) }) else null,
        onLongClickLabel = if (canSelect) stringResource(Res.string.home_action_select) else null,
        selectionMode = selecting,
        checked = checked,
        highlighted = row.id == selected,
        swipeRight = if (ChatAction.Pin in model.actions) {
            SwipeAction(Res.drawable.ic_push_pin, pinLabel) { component.onChatAction(row.id, ChatAction.Pin) }
        } else {
            null
        },
        swipeLeft = if (ChatAction.Archive in model.actions) {
            SwipeAction(Res.drawable.ic_archive, archiveLabel) { component.onChatAction(row.id, ChatAction.Archive) }
        } else {
            null
        },
        customActions = if (selecting) {
            emptyList()
        } else {
            actionLabels.map { (action, label) ->
                CustomAccessibilityAction(label) {
                    component.onChatAction(row.id, action)
                    true
                }
            }
        },
    )
}

private val ChatAction.icon: DrawableResource
    get() = when (this) {
        ChatAction.Pin -> Res.drawable.ic_push_pin
        ChatAction.Mute -> Res.drawable.ic_notifications_off
        ChatAction.Archive -> Res.drawable.ic_archive
        ChatAction.Delete -> Res.drawable.ic_delete
    }

/** Pin and Mute read Unpin and Unmute when the chat (or every selected chat) already is. */
@Composable
private fun ChatAction.label(pinned: Boolean, muted: Boolean): String = stringResource(
    when (this) {
        ChatAction.Pin -> if (pinned) Res.string.home_action_unpin else Res.string.home_action_pin
        ChatAction.Mute -> if (muted) Res.string.home_action_unmute else Res.string.home_action_mute
        ChatAction.Archive -> Res.string.home_action_archive
        ChatAction.Delete -> Res.string.home_action_delete
    },
)

@Composable
private fun ArchivedRow(count: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = pluralStringResource(Res.plurals.home_archived_label, count, count)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = label }
            .heightIn(min = AppTokens.Spacing.space700)
            .padding(horizontal = AppTokens.Spacing.space200, vertical = AppTokens.Spacing.space100),
        horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space200),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(AvatarSize.Medium), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(Res.drawable.ic_archive),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
        }
        Text(
            text = stringResource(Res.string.home_archived),
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(text = count.toString(), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Icon(
            painter = painterResource(Res.drawable.ic_chevron_right),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(AppTokens.Size.icon),
        )
    }
}

@Composable
private fun HomeEmpty(empty: ChatsComponent.Empty, model: Model, component: ChatsComponent) {
    when (empty) {
        ChatsComponent.Empty.NoChats -> {
            val inArea = model.network.inArea
            val body = when {
                inArea == null || inArea == 0 -> stringResource(Res.string.home_empty_body)
                model.fab.isNotEmpty() -> pluralStringResource(Res.plurals.home_empty_peers_fab, inArea, inArea)
                else -> pluralStringResource(Res.plurals.home_empty_peers, inArea, inArea)
            }
            EmptyState(
                title = stringResource(Res.string.home_empty_title),
                icon = painterResource(Res.drawable.ic_chat),
                body = body,
                action = if (model.liveArea != null) {
                    {
                        EmptyStateDefaults.ActionButton(
                            text = stringResource(Res.string.home_empty_open_live),
                            onClick = component::onLiveAreaClicked,
                            icon = painterResource(Res.drawable.ic_public),
                        )
                    }
                } else {
                    null
                },
            )
        }
        ChatsComponent.Empty.NoResults -> EmptyState(
            title = stringResource(Res.string.home_no_results_title),
            icon = painterResource(Res.drawable.ic_search),
            body = stringResource(Res.string.home_no_results_body, model.query),
        )
    }
}

/**
 * One action: a plain FAB. More: the Expressive FAB menu (add turns into close; the items unfold above it). The
 * last item has a "Close menu" action for screen readers. The menu's motion comes from the motion scheme, so it
 * follows reduce motion.
 */
@Composable
private fun HomeFab(
    actions: List<FabAction>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onAction: (FabAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (actions.size == 1) {
        val action = actions.single()
        FloatingActionButton(
            onClick = { onAction(action) },
            modifier = modifier.padding(AppTokens.Spacing.space200),
        ) {
            Icon(painter = painterResource(action.icon), contentDescription = stringResource(action.label))
        }
        return
    }
    val menuLabel = stringResource(Res.string.home_fab)
    val closeLabel = stringResource(Res.string.home_fab_close)
    val state = stringResource(if (expanded) Res.string.common_expanded else Res.string.common_collapsed)
    FloatingActionButtonMenu(
        expanded = expanded,
        modifier = modifier,
        button = {
            ToggleFloatingActionButton(
                checked = expanded,
                onCheckedChange = onExpandedChange,
                modifier = Modifier.semantics {
                    traversalIndex = -1f
                    contentDescription = menuLabel
                    stateDescription = state
                },
            ) {
                val showClose by remember { derivedStateOf { checkedProgress > 0.5f } }
                Icon(
                    painter = painterResource(if (showClose) Res.drawable.ic_close else Res.drawable.ic_add),
                    contentDescription = null,
                    modifier = Modifier.animateIcon({ checkedProgress }),
                )
            }
        },
    ) {
        actions.forEachIndexed { index, action ->
            val label = stringResource(action.label)
            FloatingActionButtonMenuItem(
                onClick = {
                    onExpandedChange(false)
                    onAction(action)
                },
                text = { Text(label) },
                icon = { Icon(painter = painterResource(action.icon), contentDescription = null) },
                modifier = Modifier.semantics {
                    isTraversalGroup = true
                    if (index == actions.lastIndex) {
                        customActions = listOf(
                            CustomAccessibilityAction(closeLabel) {
                                onExpandedChange(false)
                                true
                            },
                        )
                    }
                },
            )
        }
    }
}

private val FabAction.icon: DrawableResource
    get() = when (this) {
        FabAction.NewChat -> Res.drawable.ic_chat
        FabAction.NewGroup -> Res.drawable.ic_group
        FabAction.ScanQrCode -> Res.drawable.ic_qr_code_scanner
    }

private val FabAction.label: StringResource
    get() = when (this) {
        FabAction.NewChat -> Res.string.home_fab_new_chat
        FabAction.NewGroup -> Res.string.home_fab_new_group
        FabAction.ScanQrCode -> Res.string.home_fab_scan
    }

/**
 * Shows the Model's snackbar: "2 chats deleted" with Undo (long), or "You left the area…" (short). The host
 * handles the screen-reader timeout and announces it politely; the result goes back to the component.
 */
@Composable
private fun SnackbarEffect(
    snackbar: ChatsComponent.Snackbar?,
    hostState: SnackbarHostState,
    component: ChatsComponent,
) {
    val message = when (snackbar) {
        null -> null
        is ChatsComponent.Snackbar.Deleted ->
            pluralStringResource(Res.plurals.home_snackbar_deleted, snackbar.count, snackbar.count)
        is ChatsComponent.Snackbar.LeftArea ->
            pluralStringResource(Res.plurals.home_snackbar_left_area, snackbar.groupsMoved, snackbar.groupsMoved)
    }
    val undo = if (snackbar is ChatsComponent.Snackbar.Deleted) stringResource(Res.string.home_snackbar_undo) else null
    LaunchedEffect(snackbar, message) {
        if (message == null) return@LaunchedEffect
        val result = hostState.showSnackbar(
            message = message,
            actionLabel = undo,
            withDismissAction = false,
            duration = if (undo != null) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        when (result) {
            SnackbarResult.ActionPerformed -> component.onSnackbarActionClicked()
            SnackbarResult.Dismissed -> component.onSnackbarDismissed()
        }
    }
}

@Preview
@Composable
private fun HomeLightPreview() {
    AppTheme(darkTheme = false) { ChatsContent(PreviewChatsComponent()) }
}

@Preview
@Composable
private fun HomeDarkPreview() {
    AppTheme(darkTheme = true) { ChatsContent(PreviewChatsComponent()) }
}

@Preview
@Composable
private fun HomeBluetoothOffPreview() {
    AppTheme(darkTheme = false) { ChatsContent(PreviewChatsComponent(PreviewChatsComponent.State.Error)) }
}

@Preview
@Composable
private fun HomeSelectDarkPreview() {
    AppTheme(darkTheme = true) { ChatsContent(PreviewChatsComponent(PreviewChatsComponent.State.Select)) }
}

@Preview
@Composable
private fun HomeEmptyPreview() {
    AppTheme(darkTheme = false) { ChatsContent(PreviewChatsComponent(PreviewChatsComponent.State.Empty)) }
}

@Preview
@Composable
private fun HomeEmptyDarkPreview() {
    AppTheme(darkTheme = true) { ChatsContent(PreviewChatsComponent(PreviewChatsComponent.State.Empty)) }
}

@Preview
@Composable
private fun HomeMutedArchivePreview() {
    AppTheme(darkTheme = false) { ChatsContent(PreviewChatsComponent(PreviewChatsComponent.State.MutedArchive)) }
}

@Preview
@Composable
private fun HomeArchivedDarkPreview() {
    AppTheme(darkTheme = true) { ChatsContent(PreviewChatsComponent(PreviewChatsComponent.State.Archived)) }
}
