package com.yet1other.bit.ui.screens.tab.settings.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.unit.dp
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_arrow_back
import com.yet1other.bit.resources.settings_back_label
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.FloatingBarDefaults
import com.yet1other.bit.ui.common.GroupedListDefaults
import com.yet1other.bit.ui.common.LocalFloatingBarInsets
import com.yet1other.bit.ui.common.rememberAppMotion
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** Height of the back-button line; the page title starts on it. */
private val TopLineHeight = 64.dp

/** Scrolled this far, the title shows small on the back-button line. */
private val CollapseAfter = 48.dp

/**
 * A settings subpage (Settings.dc.html, Pass 3 note): a tonal back circle on the left of a 64 dp line, the
 * headline-small title on that line, scrolling with the content. Once the page scrolls past 48 dp a surface-container
 * bar fades in with the title in title-large; screen readers skip it (the real heading is in the content).
 * Titles wrap at large text, never truncate. [onBack] null hides the back button (the page sits beside the list).
 * [content] goes in a column with 16 dp side padding on the surface-container page.
 */
@Composable
internal fun SettingsPage(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    val motion = rememberAppMotion()
    val collapseAfterPx = with(LocalDensity.current) { CollapseAfter.roundToPx() }
    val collapsed by remember(collapseAfterPx) { derivedStateOf { scroll.value > collapseAfterPx } }
    val pageColor = GroupedListDefaults.pageColor
    val titleStart = if (onBack != null) 56.dp else 16.dp

    Box(
        modifier
            .fillMaxSize()
            .background(pageColor)
            .semantics { paneTitle = title },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                // Under the floating tab bar on the Settings tab itself; 0 on subpages, which cover the bar.
                .padding(bottom = LocalFloatingBarInsets.current.room),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                    .heightIn(min = TopLineHeight)
                    .padding(start = titleStart, end = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier
                        .padding(vertical = 12.dp)
                        .semantics { heading() },
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
                content = content,
            )
        }

        AnimatedVisibility(visible = collapsed, enter = motion.fadeEnter(), exit = motion.fadeExit()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(pageColor)
                    .windowInsetsPadding(FloatingBarDefaults.topWindowInsets)
                    .heightIn(min = TopLineHeight)
                    .padding(start = if (onBack != null) 64.dp else 16.dp, end = 16.dp)
                    .clearAndSetSemantics { },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(vertical = 8.dp))
            }
        }

        if (onBack != null) {
            Box(
                modifier = Modifier
                    .windowInsetsPadding(FloatingBarDefaults.topWindowInsets)
                    .heightIn(min = TopLineHeight)
                    .padding(start = FloatingBarDefaults.BarPadding)
                    // Read first, before the title and the content.
                    .semantics { traversalIndex = -1f },
                contentAlignment = Alignment.CenterStart,
            ) {
                CircleIconButton(
                    painter = painterResource(Res.drawable.ic_arrow_back),
                    contentDescription = stringResource(Res.string.settings_back_label),
                    onClick = onBack,
                    elevated = false,
                )
            }
        }
    }
}
