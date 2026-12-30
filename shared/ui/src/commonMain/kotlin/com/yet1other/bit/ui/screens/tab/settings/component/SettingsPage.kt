package com.yet1other.bit.ui.screens.tab.settings.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.common_close
import com.yet1other.bit.resources.ic_arrow_back
import com.yet1other.bit.resources.ic_close
import com.yet1other.bit.resources.settings_back_label
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.FloatingBarDefaults
import com.yet1other.bit.ui.common.GroupedListDefaults
import com.yet1other.bit.ui.common.LocalFloatingBarInsets
import com.yet1other.bit.ui.common.NotSavedSnackbar
import com.yet1other.bit.ui.common.isLargeText
import com.yet1other.bit.ui.common.rememberAppMotion
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Height of the back-button line; the page title starts on it. */
private val TopLineHeight = 64.dp

/** Scrolled this far, the title shows small on the back-button line. */
private val CollapseAfter = 48.dp

/**
 * A settings subpage (Settings.dc.html, Pass 3 note): a tonal back circle on the left of a 64 dp line, the
 * headline-small title on that line, scrolling with the content. Once the page scrolls past 48 dp a surface-container
 * bar fades in with the title in title-large; screen readers skip it (the real heading is in the content). Titles wrap
 * at large text, never truncate. [onBack] null hides the back button (the page sits beside the list). [content] goes in
 * a column with 16 dp side padding on the surface-container page. [notSaved]: "Not saved" shows at the bottom for each
 * choice the phone could not store; null for a page that stores nothing or has a snackbar of its own. [closes]: a cross
 * in place of the arrow, for a page with something to save by [action], at the end of the line.
 */
@Composable
internal fun SettingsPage(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    notSaved: Flow<Unit>? = null,
    closes: Boolean = false,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    val collapseAfterPx = with(LocalDensity.current) { CollapseAfter.roundToPx() }
    val collapsed by remember(collapseAfterPx) { derivedStateOf { scroll.value > collapseAfterPx } }

    // Large text leaves the title no room between two buttons: it goes under them.
    val underLine = action != null && isLargeText

    PageFrame(title, onBack, collapsed, modifier, notSaved, closes, action) {
        Column(
            Modifier.fillMaxSize()
                .verticalScroll(scroll)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                )
                // Under the floating tab bar on the Settings tab itself; 0 on subpages, which cover the bar.
                .padding(bottom = LocalFloatingBarInsets.current.room),
        ) {
            if (underLine) Spacer(Modifier.height(TopLineHeight))
            PageTitle(
                title,
                titleStart = if (onBack != null && !underLine) 56.dp else 16.dp,
                titleEnd = if (action != null && !underLine) 112.dp else 16.dp,
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
                content = content,
            )
        }
    }
}

/**
 * [SettingsPage] over a lazy list, for a page too long to lay out at once (the open-source licenses). The title is the
 * list's first item; [content] adds the rest, with 16 dp side padding already applied.
 */
@Composable
internal fun SettingsLazyPage(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val collapseAfterPx = with(LocalDensity.current) { CollapseAfter.roundToPx() }
    val collapsed by
        remember(state, collapseAfterPx) {
            derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > collapseAfterPx }
        }
    val bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()

    PageFrame(title, onBack, collapsed, modifier) {
        LazyColumn(
            state = state,
            modifier =
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            contentPadding =
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = bottom + LocalFloatingBarInsets.current.room + 16.dp,
                ),
        ) {
            item(key = TITLE_KEY, contentType = TITLE_KEY) {
                // The list already pads 16 dp at the start.
                PageTitle(title, titleStart = if (onBack != null) 40.dp else 0.dp, bottomGap = 8.dp)
            }
            content()
        }
    }
}

private const val TITLE_KEY = "settings-page-title"

/** The page behind the content, with the bar that fades in once [collapsed] and the back button. */
@Composable
private fun PageFrame(
    title: String,
    onBack: (() -> Unit)?,
    collapsed: Boolean,
    modifier: Modifier,
    notSaved: Flow<Unit>? = null,
    closes: Boolean = false,
    action: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val motion = rememberAppMotion()
    val pageColor = GroupedListDefaults.pageColor

    Box(
        modifier.fillMaxSize().background(pageColor).semantics { paneTitle = title },
    ) {
        content()

        AnimatedVisibility(visible = collapsed, enter = motion.fadeEnter(), exit = motion.fadeExit()) {
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .background(pageColor)
                        .windowInsetsPadding(FloatingBarDefaults.topWindowInsets)
                        .heightIn(min = TopLineHeight)
                        .padding(start = if (onBack != null) 64.dp else 16.dp, end = 16.dp)
                        .clearAndSetSemantics {},
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 8.dp))
            }
        }

        if (onBack != null) {
            Box(
                modifier =
                    Modifier.windowInsetsPadding(FloatingBarDefaults.topWindowInsets)
                        .heightIn(min = TopLineHeight)
                        .padding(start = FloatingBarDefaults.BarPadding)
                        // Read first, before the title and the content.
                        .semantics { traversalIndex = -1f },
                contentAlignment = Alignment.CenterStart,
            ) {
                CircleIconButton(
                    painter = painterResource(if (closes) Res.drawable.ic_close else Res.drawable.ic_arrow_back),
                    contentDescription =
                        stringResource(if (closes) Res.string.common_close else Res.string.settings_back_label),
                    onClick = onBack,
                    elevated = false,
                )
            }
        }

        if (action != null) {
            Box(
                modifier =
                    Modifier.align(Alignment.TopEnd)
                        .windowInsetsPadding(FloatingBarDefaults.topWindowInsets)
                        .heightIn(min = TopLineHeight)
                        .padding(end = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                action()
            }
        }

        if (notSaved != null) {
            NotSavedSnackbar(
                notSaved,
                Modifier.align(Alignment.BottomCenter)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                    )
                    .padding(16.dp),
            )
        }
    }
}

/** The headline-small title on the 64 dp back-button line; the page's heading for screen readers. */
@Composable
private fun PageTitle(title: String, titleStart: Dp, titleEnd: Dp = 16.dp, bottomGap: Dp = 0.dp) {
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                .padding(start = titleStart, end = titleEnd, bottom = bottomGap)
                .heightIn(min = TopLineHeight),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(vertical = 12.dp).semantics { heading() },
        )
    }
}
