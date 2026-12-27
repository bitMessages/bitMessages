package com.yet1other.bit.ui.screens.tab.chats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.group.GroupMembership
import com.yet1other.bit.feature.tab.chats.ChatsComponent
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Bluetooth
import com.yet1other.bit.feature.tab.chats.ChatsComponent.ChatAction
import com.yet1other.bit.feature.tab.chats.ChatsComponent.FabAction
import com.yet1other.bit.feature.tab.chats.ChatsComponent.Model
import com.yet1other.bit.feature.tab.chats.ChatsComponent.WipeCountdown
import com.yet1other.bit.feature.tab.chats.PreviewChatsComponent
import com.yet1other.bit.feature.tab.main.search.PreviewSearchComponent
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.AppTokens
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.action_open_location
import com.yet1other.bit.resources.common_collapsed
import com.yet1other.bit.resources.common_expanded
import com.yet1other.bit.resources.groups_delete_chat
import com.yet1other.bit.resources.groups_leave_action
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
import com.yet1other.bit.resources.home_chip_short_bluetooth_off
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
import com.yet1other.bit.resources.home_live_area_bluetooth_off
import com.yet1other.bit.resources.home_live_area_label
import com.yet1other.bit.resources.home_live_area_label_state
import com.yet1other.bit.resources.home_live_area_location_off
import com.yet1other.bit.resources.home_live_area_nobody
import com.yet1other.bit.resources.home_live_area_not_allowed
import com.yet1other.bit.resources.home_live_area_sub
import com.yet1other.bit.resources.home_location_off_body
import com.yet1other.bit.resources.home_location_off_title
import com.yet1other.bit.resources.home_network_location_off
import com.yet1other.bit.resources.home_network_not_allowed
import com.yet1other.bit.resources.home_no_results_body
import com.yet1other.bit.resources.home_no_results_title
import com.yet1other.bit.resources.home_row_unread
import com.yet1other.bit.resources.home_selected
import com.yet1other.bit.resources.home_snackbar_deleted
import com.yet1other.bit.resources.home_snackbar_left_area
import com.yet1other.bit.resources.home_snackbar_undo
import com.yet1other.bit.resources.home_title
import com.yet1other.bit.resources.ic_add
import com.yet1other.bit.resources.ic_archive
import com.yet1other.bit.resources.ic_bluetooth
import com.yet1other.bit.resources.ic_bluetooth_disabled
import com.yet1other.bit.resources.ic_chat
import com.yet1other.bit.resources.ic_chevron_right
import com.yet1other.bit.resources.ic_close
import com.yet1other.bit.resources.ic_delete
import com.yet1other.bit.resources.ic_group_add
import com.yet1other.bit.resources.ic_location_off
import com.yet1other.bit.resources.ic_logout
import com.yet1other.bit.resources.ic_notifications_off
import com.yet1other.bit.resources.ic_public
import com.yet1other.bit.resources.ic_push_pin
import com.yet1other.bit.resources.ic_qr_code_scanner
import com.yet1other.bit.resources.ic_radar
import com.yet1other.bit.resources.ic_search
import com.yet1other.bit.resources.tab_chats
import com.yet1other.bit.ui.common.AppPageSlot
import com.yet1other.bit.ui.common.AppSearchBarDefaults
import com.yet1other.bit.ui.common.AvatarSize
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.EmptyPage
import com.yet1other.bit.ui.common.EmptyState
import com.yet1other.bit.ui.common.EmptyStateDefaults
import com.yet1other.bit.ui.common.LocalFloatingBarInsets
import com.yet1other.bit.ui.common.NetworkChip
import com.yet1other.bit.ui.common.NetworkChipDefaults
import com.yet1other.bit.ui.common.NotSavedEffect
import com.yet1other.bit.ui.common.frostedBar
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.screens.tab.chats.component.ChatRow
import com.yet1other.bit.ui.screens.tab.chats.component.SwipeAction
import com.yet1other.bit.ui.screens.tab.chats.component.UnreadBadge
import com.yet1other.bit.ui.screens.tab.chats.component.WindowFocusLostEffect
import com.yet1other.bit.ui.screens.tab.chats.component.WipeSnackbar
import com.yet1other.bit.ui.screens.tab.chats.component.WipeTitle
import com.yet1other.bit.ui.screens.tab.chats.component.WipeTitleStyle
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
 * C2 Home, the Chats tab's list: the top row with the title and the network chip (on the rail also the search
 * circle), the Bluetooth card when the mesh cannot run, the Live area row, the chats in one flat list, the Archived
 * row, the FAB menu and the snackbars. The list scrolls under the top row and the status bar, which stay in place
 * behind a frosted band. Long press starts the selection; its bar takes the top row's place. The Archived page slides
 * over the list ([AppPageSlot]) and the network details open as a sheet. A long press on the title starts the countdown
 * to the emergency wipe ([WipeTitle], [WipeSnackbar]).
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
    val sheetSlot by component.sheetSlot.subscribeAsState()
    val listState = rememberLazyListState()

    AppPageSlot(
        slot = component.pageSlot,
        backHandler = component.backHandler,
        onBack = { page ->
            when (page) {
                is ChatsComponent.Page.Archive -> page.component.onBackClicked()
            }
        },
        page = { page ->
            when (page) {
                is ChatsComponent.Page.Archive -> ArchiveContent(page.component, selected = selected)
            }
        },
        modifier = modifier.fillMaxSize(),
    ) {
        HomeScreen(component = component, selected = selected, listState = listState, search = search)
    }

    sheetSlot.child?.instance?.let { sheet ->
        when (sheet) {
            is ChatsComponent.Sheet.Network ->
                NetworkSheet(sheet.component, onDismissRequest = component::onSheetDismissed)
        }
    }
}

/** Room under the last row for the FAB (56 dp) and its 16 dp margin. */
private val FabRoom = 88.dp

/** Above the tab bar the content fades into a blur (40 dp): a snackbar with no button under it stands clear of that. */
private val BlurAboveBar = 24.dp

@Composable
private fun HomeScreen(
    component: ChatsComponent,
    selected: ChatId?,
    listState: LazyListState,
    search: SearchComponent?,
) {
    val model by component.model.subscribeAsState()
    val countdown by component.wipeCountdown.subscribeAsState()
    var touchRefused by remember { mutableStateOf(false) }
    val searching = search?.model?.subscribeAsState()?.value?.active == true
    val searchInTopRow = LocalSearchInTopRow.current
    val motion = rememberAppMotion()
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val snackbarHostState = remember { SnackbarHostState() }
    SnackbarEffect(model.snackbar, snackbarHostState, component)
    NotSavedEffect(component.notSaved, snackbarHostState)
    WindowFocusLostEffect(component::onWindowFocusLost)

    val selecting = model.selection != null
    val hasFab = model.fab.isNotEmpty() && !selecting && !searching
    // The countdown takes the button's place; the list keeps its room, so that it doesn't move.
    val showFab = hasFab && countdown !is WipeCountdown.Running
    var fabExpanded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(showFab) { if (!showFab) fabExpanded = false }

    // The top row stays on screen while the list scrolls (N6 changelog, Dec 11); only the tab bar hides.
    val barHeight = remember { mutableIntStateOf(0) }

    // Telegram-style frosted header: the list scrolls under the status bar and the top row, blurred.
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
                        contentPadding = PaddingValues(top = top, bottom = bottom),
                        above = barHeightDp + if (searchInTopRow) 0.dp else AppTokens.Spacing.space100,
                        below = barInsets.room + AppTokens.Spacing.space200,
                        modifier = Modifier.fillMaxSize().hazeSource(hazeState),
                    )
                } else {
                    HomeList(
                        model = model,
                        component = component,
                        selected = selected,
                        state = listState,
                        contentPadding = PaddingValues(top = top, bottom = bottom),
                        above = barHeightDp,
                        below = barInsets.room + if (hasFab) FabRoom else AppTokens.Spacing.space200,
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
                        HomeTopRow(
                            model = model,
                            countdown = countdown,
                            component = component,
                            search = search.takeIf { searchInTopRow },
                            searching = searching,
                            onTouchRefused = { touchRefused = true },
                        )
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
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottom + barInsets.current + if (showFab) FabRoom else BlurAboveBar)
                    .semantics { traversalIndex = 1f },
            ) {
                SnackbarHost(
                    hostState = snackbarHostState,
                    snackbar = { data -> Snackbar(data, modifier = Modifier.padding(AppTokens.Spacing.space200)) },
                )
                // Also while rows are selected: a selection that began meanwhile leaves the countdown running.
                WipeSnackbar(
                    countdown = countdown,
                    touchRefused = touchRefused,
                    onCancel = component::onWipeCancelled,
                    onNoticeDismissed = component::onWipeNoticeDismissed,
                    onRefusalDismissed = { touchRefused = false },
                )
            }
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

/** [contentPadding]: the system bars; [above] and [below]: the app's own bars inside them. */
@Composable
private fun HomeList(
    model: Model,
    component: ChatsComponent,
    selected: ChatId?,
    state: LazyListState,
    contentPadding: PaddingValues,
    above: Dp,
    below: Dp,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        state = state,
        modifier = modifier,
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + above,
            bottom = contentPadding.calculateBottomPadding() + below,
        ),
    ) {
        model.empty?.let { empty ->
            item(key = "empty", contentType = "empty") {
                EmptyPage(
                    above = above,
                    below = below,
                    before = {
                        if (model.network.bluetooth != Bluetooth.On) {
                            BluetoothCard(model.network.bluetooth, onAction = component::onBluetoothActionClicked)
                        }
                        model.liveArea?.let { LiveAreaRow(it, model.network.bluetooth, onClick = component::onLiveAreaClicked) }
                        // Saved messages stays on top even with no private chat yet.
                        model.rows.forEach { row -> key(row.id) { HomeRow(row, model, selected, component, Modifier) } }
                    },
                    after = {
                        model.archived?.let { ArchivedRow(it, unread = model.archivedUnread, onClick = component::onArchivedClicked) }
                    },
                ) { HomeEmpty(empty, model, component) }
            }
            return@LazyColumn
        }
        if (model.network.bluetooth != Bluetooth.On) {
            item(key = "bluetooth", contentType = "bluetooth") {
                BluetoothCard(model.network.bluetooth, onAction = component::onBluetoothActionClicked)
            }
        }
        model.liveArea?.let { live ->
            item(key = "live", contentType = "live") {
                LiveAreaRow(live, model.network.bluetooth, onClick = component::onLiveAreaClicked)
            }
        }
        items(model.rows, key = { "r-${it.id.value}" }, contentType = { "row" }) { row ->
            HomeRow(row, model, selected, component, rowAnimation())
        }
        model.archived?.let { count ->
            item(key = "archived", contentType = "archived") {
                ArchivedRow(count, unread = model.archivedUnread, onClick = component::onArchivedClicked)
            }
        }
    }
}

/**
 * The 64 dp top row: the app's title on the left and the network chip on the right. The title is always whole: the chip
 * is an icon and the number of people in the area, and says what is off only where that leaves the title its room. On
 * the rail the search circle follows the chip and widens across the row while open, the title and the chip gone.
 */
@Composable
private fun HomeTopRow(
    model: Model,
    countdown: WipeCountdown,
    component: ChatsComponent,
    search: SearchComponent?,
    searching: Boolean,
    onTouchRefused: () -> Unit,
) {
    val chip = model.network
    val colors = MaterialTheme.colorScheme
    val error = chip.bluetooth != Bluetooth.On
    val textMeasurer = rememberTextMeasurer()
    val titleWidth = textMeasurer.widthOf(stringResource(Res.string.home_title), WipeTitleStyle)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(AppSearchBarDefaults.OuterPadding)) {
        val errorText = chipErrorText(chip.bluetooth)?.takeIf { text ->
            chipTextFits(
                row = maxWidth,
                title = titleWidth,
                chipText = textMeasurer.widthOf(text, NetworkChipDefaults.textStyle),
                withSearch = search != null,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AppTokens.Size.touchTarget),
            horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space100),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!searching) {
                Box(Modifier.weight(1f)) {
                    WipeTitle(countdown, onLongPressed = component::onTitleLongPressed, onTouchRefused = onTouchRefused)
                }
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
                    text = if (error) errorText else chip.inArea?.toString(),
                    iconTint = when {
                        error -> colors.error
                        (chip.inArea ?: 0) > 0 -> colors.primary
                        else -> colors.onSurfaceVariant
                    },
                    textColor = if (error) colors.error else colors.onSurface,
                    glass = true,
                )
            }
            if (search != null) {
                TopRowSearch(search, if (searching) Modifier.weight(1f) else Modifier.width(AppTokens.Size.touchTarget))
            }
        }
    }
}

@Composable
private fun TextMeasurer.widthOf(text: String, style: TextStyle): Dp =
    with(LocalDensity.current) { measure(text, style, softWrap = false, maxLines = 1).size.width.toDp() }

/**
 * Whether the network chip can say [chipText] in a top row [row] wide and leave the title its whole width. With
 * [withSearch] the search circle follows the chip.
 */
internal fun chipTextFits(row: Dp, title: Dp, chipText: Dp, withSearch: Boolean): Boolean {
    val gap = AppTokens.Spacing.space100
    val search = if (withSearch) gap + AppTokens.Size.touchTarget else 0.dp
    return title + gap + NetworkChipDefaults.width(chipText) + search <= row
}

/** What is off, in the chip's few words; null while Bluetooth is on and the chip counts the people in the area. */
@Composable
private fun chipErrorText(bluetooth: Bluetooth): String? = when (bluetooth) {
    Bluetooth.On -> null
    Bluetooth.Off -> stringResource(Res.string.home_chip_short_bluetooth_off)
    Bluetooth.NotAllowed -> stringResource(Res.string.home_network_not_allowed)
    Bluetooth.LocationOff -> stringResource(Res.string.home_network_location_off)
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
    val rows = model.rows.filter { it.id in selection.ids }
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
        // One group can be left at a time: each has its own question.
        val leaves = rows.singleOrNull()?.canLeave == true
        val removed = rows.singleOrNull()?.membership == GroupMembership.Removed
        ChatAction.entries.filter { it in model.actions && (it != ChatAction.Leave || leaves) }.forEach { action ->
            CircleIconButton(
                painter = painterResource(if (action == ChatAction.Leave && removed) Res.drawable.ic_delete else action.icon),
                contentDescription = action.label(pinned = allPinned, muted = allMuted, removed = removed),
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

/**
 * "Live area · 12 in this area · Public": the public chat of everyone in range, always the first row. While the mesh
 * cannot run it says what to turn on to join.
 */
@Composable
private fun LiveAreaRow(live: ChatsComponent.LiveArea, bluetooth: Bluetooth, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val title = stringResource(Res.string.home_live_area)
    val toJoin = when (bluetooth) {
        Bluetooth.On -> if (live.inArea == 0) Res.string.home_live_area_nobody else null
        Bluetooth.Off -> Res.string.home_live_area_bluetooth_off
        Bluetooth.NotAllowed -> Res.string.home_live_area_not_allowed
        Bluetooth.LocationOff -> Res.string.home_live_area_location_off
    }?.let { stringResource(it) }
    val sub = toJoin ?: pluralStringResource(Res.plurals.home_live_area_sub, live.inArea, live.inArea)
    val label = if (toJoin != null) {
        stringResource(Res.string.home_live_area_label_state, toJoin)
    } else {
        pluralStringResource(Res.plurals.home_live_area_label, live.inArea, live.inArea)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = label }
            .heightIn(min = AppTokens.Spacing.space900)
            .padding(horizontal = AppTokens.Spacing.space200, vertical = AppTokens.Spacing.space100),
        horizontalArrangement = Arrangement.spacedBy(AppTokens.Spacing.space200),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(AvatarSize.Medium).clip(CircleShape).background(colors.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(Res.drawable.ic_public),
                contentDescription = null,
                tint = colors.onSecondaryContainer,
                modifier = Modifier.size(AppTokens.Size.icon),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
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
    val actions = model.actions.filter { row.allows(it) }
    val canSelect = !selecting && actions.isNotEmpty()
    val pinLabel = ChatAction.Pin.label(pinned = row.pinned, muted = row.muted)
    val archiveLabel = ChatAction.Archive.label(pinned = row.pinned, muted = row.muted)
    val actionLabels = ChatAction.entries.filter { it in actions }
        .associateWith { it.label(pinned = row.pinned, muted = row.muted, removed = row.membership == GroupMembership.Removed) }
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
        swipeRight = if (ChatAction.Pin in actions) {
            SwipeAction(Res.drawable.ic_push_pin, pinLabel) { component.onChatAction(row.id, ChatAction.Pin) }
        } else {
            null
        },
        swipeLeft = if (ChatAction.Archive in actions) {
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

private fun ChatsComponent.Row.allows(action: ChatAction): Boolean = when (action) {
    ChatAction.Pin -> kind.capabilities.canPin
    ChatAction.Mute -> kind.capabilities.canMute
    ChatAction.Archive -> kind.capabilities.canArchive
    ChatAction.Delete -> kind.capabilities.canDelete
    ChatAction.Leave -> canLeave
}

private val ChatAction.icon: DrawableResource
    get() = when (this) {
        ChatAction.Pin -> Res.drawable.ic_push_pin
        ChatAction.Mute -> Res.drawable.ic_notifications_off
        ChatAction.Archive -> Res.drawable.ic_archive
        ChatAction.Delete -> Res.drawable.ic_delete
        ChatAction.Leave -> Res.drawable.ic_logout
    }

/** Pin and Mute read Unpin and Unmute when the chat (or every selected chat) already is. Once you were [removed], leaving is "Delete chat". */
@Composable
private fun ChatAction.label(pinned: Boolean, muted: Boolean, removed: Boolean = false): String = stringResource(
    when (this) {
        ChatAction.Pin -> if (pinned) Res.string.home_action_unpin else Res.string.home_action_pin
        ChatAction.Mute -> if (muted) Res.string.home_action_unmute else Res.string.home_action_mute
        ChatAction.Archive -> Res.string.home_action_archive
        ChatAction.Delete -> Res.string.home_action_delete
        ChatAction.Leave -> if (removed) Res.string.groups_delete_chat else Res.string.groups_leave_action
    },
)

/**
 * The Archived row: [count] archived chats, or the neutral unread badge when they hold [unread] messages (archived
 * chats with new messages are muted ones, so the badge is never the tertiary one).
 */
@Composable
private fun ArchivedRow(count: Int, unread: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val chats = pluralStringResource(Res.plurals.home_archived_label, count, count)
    val label = if (unread > 0) "$chats. ${pluralStringResource(Res.plurals.home_row_unread, unread, unread)}" else chats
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
        if (unread > 0) {
            UnreadBadge(unread, muted = true)
        } else {
            Text(text = count.toString(), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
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
        FabAction.NewGroup -> Res.drawable.ic_group_add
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
            pluralStringResource(Res.plurals.home_snackbar_left_area, snackbar.groups, snackbar.groups)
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

/** The smallest phone, 320 dp: nobody in the area, then each thing that can be off. */
@Preview(widthDp = 320)
@Composable
private fun HomeTopRowNarrowPhonePreview() = HomeTopRowPreview(rail = false)

/** The list pane of an open fold, with the search circle of the rail. */
@Preview(widthDp = 300)
@Composable
private fun HomeTopRowFoldPanePreview() = HomeTopRowPreview(rail = true)

@Composable
private fun HomeTopRowPreview(rail: Boolean) {
    AppTheme(darkTheme = false) {
        Surface {
            Column {
                listOf(
                    ChatsComponent.NetworkChip(Bluetooth.On, inArea = 0),
                    ChatsComponent.NetworkChip(Bluetooth.On, inArea = 128),
                    ChatsComponent.NetworkChip(Bluetooth.Off, inArea = null),
                    ChatsComponent.NetworkChip(Bluetooth.NotAllowed, inArea = null),
                    ChatsComponent.NetworkChip(Bluetooth.LocationOff, inArea = null),
                ).forEach { chip ->
                    val chats = PreviewChatsComponent(network = chip)
                    HomeTopRow(
                        model = chats.model.value,
                        countdown = WipeCountdown.Hidden,
                        component = chats,
                        search = if (rail) PreviewSearchComponent() else null,
                        searching = false,
                        onTouchRefused = {},
                    )
                }
            }
        }
    }
}

@Preview
@Composable
private fun HomeWipeCountdownPreview() {
    AppTheme(darkTheme = false) { ChatsContent(PreviewChatsComponent(PreviewChatsComponent.State.WipeCountdown)) }
}

@Preview
@Composable
private fun HomeWipeCountdownDarkPreview() {
    AppTheme(darkTheme = true) { ChatsContent(PreviewChatsComponent(PreviewChatsComponent.State.WipeCountdown)) }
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

@Preview(widthDp = 320, heightDp = 568, fontScale = 2f)
@Composable
private fun HomeEmptySmallLargeTextPreview() {
    AppTheme(darkTheme = false) { ChatsContent(PreviewChatsComponent(PreviewChatsComponent.State.Empty)) }
}
