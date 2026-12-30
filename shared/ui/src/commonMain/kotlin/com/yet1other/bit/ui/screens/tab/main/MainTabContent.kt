package com.yet1other.bit.ui.screens.tab.main

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Badge
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.rememberNavigationSuiteScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.feature.tab.main.tab.TabComponent
import com.yet1other.bit.feature.tab.main.tab.TabComponent.MainChild
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_outbox
import com.yet1other.bit.resources.ic_outbox_filled
import com.yet1other.bit.resources.ic_person
import com.yet1other.bit.resources.ic_person_filled
import com.yet1other.bit.resources.ic_settings
import com.yet1other.bit.resources.ic_settings_filled
import com.yet1other.bit.resources.outbox_failed
import com.yet1other.bit.resources.tab_chats
import com.yet1other.bit.resources.tab_outbox
import com.yet1other.bit.resources.tab_people
import com.yet1other.bit.resources.tab_settings
import com.yet1other.bit.ui.common.AnimatedTabIcon
import com.yet1other.bit.ui.common.AppNavigationSuiteScaffold
import com.yet1other.bit.ui.common.AppNavigationType
import com.yet1other.bit.ui.common.BarSearch
import com.yet1other.bit.ui.common.FloatingBarInsets
import com.yet1other.bit.ui.common.FloatingTabBar
import com.yet1other.bit.ui.common.FloatingTabBarDefaults
import com.yet1other.bit.ui.common.FloatingTabItem
import com.yet1other.bit.ui.common.LocalFloatingBarInsets
import com.yet1other.bit.ui.common.TabIconMotion
import com.yet1other.bit.ui.common.rememberAppMotion
import com.yet1other.bit.ui.common.rememberAppNavigationType
import com.yet1other.bit.ui.common.rememberFloatingTabBarState
import com.yet1other.bit.ui.screens.tab.chats.main.ChatsPanelContent
import com.yet1other.bit.ui.screens.tab.chats.main.rememberCreate
import com.yet1other.bit.ui.screens.tab.main.search.LocalSearchInTopRow
import com.yet1other.bit.ui.screens.tab.main.search.rememberBackProgress
import com.yet1other.bit.ui.screens.tab.main.search.searchPlaceholder
import com.yet1other.bit.ui.screens.tab.outbox.OutboxContent
import com.yet1other.bit.ui.screens.tab.people.PeoplePanelContent
import com.yet1other.bit.ui.screens.tab.settings.SettingsPanelContent
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The tabs (design N6). On a compact window the [FloatingTabBar] floats over the tab, which runs under it to the screen
 * edge; wider windows get Material's wide rail (collapsed, expanded from 1200 dp) with labels
 * ([AppNavigationSuiteScaffold]). From expanded width (840 dp) the tabs show list and details side by side (passed to
 * the component as the panels mode). Tabs switch instantly; the new tab's icon plays its motion ([AnimatedTabIcon]).
 * The Outbox tab carries the failed count as a badge ("Outbox, 1 failed"). Rail labels stop growing at 150 % so the
 * rail keeps its shape.
 *
 * On one pane an open chat, profile or subpage (and the Archived page) takes the whole screen, so the navigation hides
 * while it is shown. The bar also hides on downward scroll and while the keyboard is up.
 *
 * Search is a state of Chats and People, opened from the field over the bar: the tab's own list switches to its search
 * state. Outbox and Settings have no field. Beside the field of Chats stands the create button. On the rail the tabs
 * show both in their own top row instead ([LocalSearchInTopRow]).
 */
@Composable
fun MainTabContent(component: TabComponent, modifier: Modifier = Modifier) {
    val twoPanes =
        currentWindowAdaptiveInfoV2()
            .windowSizeClass
            .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    LaunchedEffect(component, twoPanes) {
        component.setPanelsMode(if (twoPanes) ChildPanelsMode.DUAL else ChildPanelsMode.SINGLE)
    }

    val stack by component.childStack.subscribeAsState()
    val model by component.model.subscribeAsState()
    val active = stack.active.instance
    val selected = active.tab
    val type = rememberAppNavigationType()

    val navigation = rememberNavigationSuiteScaffoldState()
    val detailsOnly = active.showsDetailsOnly()
    LaunchedEffect(navigation, detailsOnly) {
        if (detailsOnly) navigation.hide() else navigation.show()
    }
    val barSearch by component.barSearch.subscribeAsState()
    val searchModel = barSearch.search?.model?.subscribeAsState()
    val fieldOverTabs by remember(searchModel) { derivedStateOf { searchModel?.value?.active == false } }
    val barState = rememberFloatingTabBarState()
    LaunchedEffect(selected) { barState.show() }

    val failed = model.outboxFailed
    val failedLabel = if (failed > 0) pluralStringResource(Res.plurals.outbox_failed, failed, failed) else null
    val badge: @Composable () -> Unit = {
        Badge(Modifier.clearAndSetSemantics { contentDescription = failedLabel.orEmpty() }) { Text(failed.toString()) }
    }
    val hazeState = rememberHazeState()
    val motion = rememberAppMotion()

    val barShown = type == AppNavigationType.FloatingBar && !detailsOnly
    val room = if (barShown) FloatingTabBarDefaults.room(withField = fieldOverTabs) else 0.dp
    val barRoom by
        animateDpAsState(
            if (barState.visible) room else 0.dp,
            motion.defaultSpatial(),
        )
    val barInsets =
        FloatingBarInsets(
            room = room,
            // The spring goes a little below zero, and a padding may not.
            current = barRoom.coerceAtLeast(0.dp),
        )

    AppNavigationSuiteScaffold(
        type = type,
        modifier = modifier,
        state = navigation,
        railItems = { RailItems(type, selected, failedLabel?.let { badge }, component) },
        floatingBar = {
            val tabs =
                Tab.entries.map { tab ->
                    val name = stringResource(tab.label)
                    FloatingTabItem(
                        label = name,
                        contentDescription =
                            if (tab == Tab.Outbox && failedLabel != null) "$name, $failedLabel" else name,
                        motion = tab.motion,
                        outline = tab.icon?.let { painterResource(it) },
                        filled = tab.selectedIcon?.let { painterResource(it) },
                        badge =
                            if (tab == Tab.Outbox && failedLabel != null) {
                                { badge() }
                            } else {
                                null
                            },
                    )
                }
            FloatingTabBar(
                tabs = tabs,
                selectedIndex = selected.ordinal,
                onSelect = { component.open(Tab.entries[it]) },
                state = barState,
                hazeState = hazeState,
                search = rememberBarSearch(barSearch.search),
                create =
                    (active as? MainChild.ChatsChild)
                        ?.component
                        ?.panels
                        ?.subscribeAsState()
                        ?.value
                        ?.main
                        ?.instance
                        ?.rememberCreate(),
                // Settings sits on a surface-container page, so its band takes that wash (N6).
                bandColor =
                    if (selected == Tab.Settings) {
                        MaterialTheme.colorScheme.surfaceContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
            )
        },
    ) {
        CompositionLocalProvider(
            LocalFloatingBarInsets provides barInsets,
            LocalSearchInTopRow provides (type != AppNavigationType.FloatingBar),
        ) {
            Box(
                Modifier.fillMaxSize()
                    .hazeSource(hazeState)
                    .then(
                        if (type == AppNavigationType.FloatingBar) Modifier.nestedScroll(barState.nestedScroll)
                        else Modifier,
                    ),
            ) {
                Children(stack = component.childStack) { child ->
                    when (val instance = child.instance) {
                        is MainChild.ChatsChild -> ChatsPanelContent(instance.component)
                        is MainChild.PeopleChild -> PeoplePanelContent(instance.component)
                        is MainChild.OutboxChild -> OutboxContent(instance.component)
                        is MainChild.SettingsChild -> SettingsPanelContent(instance.component)
                    }
                }
            }
        }
    }
}

/** The shown tab's search for the bar: none on Outbox and Settings. */
@Composable
private fun rememberBarSearch(search: SearchComponent?): BarSearch? {
    if (search == null) return null
    val model by search.model.subscribeAsState()
    val backProgress by search.rememberBackProgress()
    return BarSearch(
        open = model.active,
        query = model.query,
        placeholder = searchPlaceholder(search.origin),
        backProgress = backProgress,
        onOpen = search::onOpen,
        onQueryChange = search::onQueryChanged,
        onClose = search::onCloseClicked,
        onSubmit = search::onSearchSubmitted,
    )
}

/** The rail's items: Material's NavigationSuiteItem with the animated icons and labels. */
@Composable
private fun RailItems(
    type: AppNavigationType,
    selected: Tab,
    outboxBadge: (@Composable () -> Unit)?,
    component: TabComponent,
) {
    val density = LocalDensity.current
    val labelDensity = Density(density.density, density.fontScale.coerceAtMost(MaxLabelFontScale))
    Tab.entries.forEach { tab ->
        val isSelected = tab == selected
        NavigationSuiteItem(
            selected = isSelected,
            onClick = { component.open(tab) },
            icon = {
                AnimatedTabIcon(
                    motion = tab.motion,
                    outline = tab.icon?.let { painterResource(it) },
                    filled = tab.selectedIcon?.let { painterResource(it) },
                    selected = isSelected,
                    tint = LocalContentColor.current,
                )
            },
            label = {
                CompositionLocalProvider(LocalDensity provides labelDensity) {
                    Text(stringResource(tab.label), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            navigationSuiteType = type.suiteType,
            badge = if (tab == Tab.Outbox) outboxBadge else null,
        )
    }
}

/** Android caps navigation labels at 150 % (design: Nav); the icons and the bar keep their size. */
private const val MaxLabelFontScale = 1.5f

/** The Chats glyph (two bubbles) is drawn by [AnimatedTabIcon] itself, so it has no drawables. */
private enum class Tab(
    val icon: DrawableResource?,
    val selectedIcon: DrawableResource?,
    val label: StringResource,
    val motion: TabIconMotion,
) {
    Chats(null, null, Res.string.tab_chats, TabIconMotion.Chats),
    People(Res.drawable.ic_person, Res.drawable.ic_person_filled, Res.string.tab_people, TabIconMotion.People),
    Outbox(Res.drawable.ic_outbox, Res.drawable.ic_outbox_filled, Res.string.tab_outbox, TabIconMotion.Outbox),
    Settings(
        Res.drawable.ic_settings,
        Res.drawable.ic_settings_filled,
        Res.string.tab_settings,
        TabIconMotion.Settings,
    ),
}

private val MainChild.tab: Tab
    get() =
        when (this) {
            is MainChild.ChatsChild -> Tab.Chats
            is MainChild.PeopleChild -> Tab.People
            is MainChild.OutboxChild -> Tab.Outbox
            is MainChild.SettingsChild -> Tab.Settings
        }

private fun TabComponent.open(tab: Tab) =
    when (tab) {
        Tab.Chats -> openChats()
        Tab.People -> openPeople()
        Tab.Outbox -> openOutbox()
        Tab.Settings -> openSettings()
    }

/** True while this tab shows its details alone (one pane), covering the list and the navigation. */
@Composable
private fun MainChild.showsDetailsOnly(): Boolean =
    when (this) {
        is MainChild.ChatsChild -> {
            val panels by component.panels.subscribeAsState()
            val page by panels.main.instance.pageSlot.subscribeAsState()
            panels.detailsOnly || (panels.mode == ChildPanelsMode.SINGLE && page.child != null)
        }
        is MainChild.PeopleChild -> component.panels.subscribeAsState().value.detailsOnly
        is MainChild.SettingsChild -> {
            val panels by component.panels.subscribeAsState()
            val page by panels.main.instance.pageSlot.subscribeAsState()
            panels.detailsOnly || (panels.mode == ChildPanelsMode.SINGLE && page.child != null)
        }
        is MainChild.OutboxChild -> false
    }

private val ChildPanels<*, *, *, *, *, *>.detailsOnly: Boolean
    get() = mode == ChildPanelsMode.SINGLE && (details != null || extra != null)
