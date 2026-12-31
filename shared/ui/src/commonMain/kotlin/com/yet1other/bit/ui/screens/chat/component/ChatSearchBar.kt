package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.chat.main.ChatComponent.Search
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.common.AppSearchBar
import com.yet1other.bit.ui.common.CircleIconButton
import com.yet1other.bit.ui.common.FloatingTopBar
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * Telegram's search in a chat, in place of the top bar: Close, the search field with "1 of 3" (or "No results") at its
 * end, then older (up) and newer (down). The field takes focus when it opens empty; the search key on the keyboard puts
 * the keyboard away so the match can be read. The count is a polite live region.
 */
@Composable
internal fun ChatSearchBar(
    search: Search,
    onQueryChange: (String) -> Unit,
    onOlderClick: () -> Unit,
    onNewerClick: () -> Unit,
    onCloseClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        if (search.query.isEmpty()) focus.requestFocus()
    }
    FloatingTopBar(
        modifier = modifier,
        navigationIcon = {
            CircleIconButton(
                painter = painterResource(Res.drawable.ic_arrow_back),
                contentDescription = stringResource(Res.string.chat_search_close),
                onClick = onCloseClick,
            )
        },
        title = {
            AppSearchBar(
                query = search.query,
                onQueryChange = onQueryChange,
                placeholder = stringResource(Res.string.chat_search_hint),
                modifier = Modifier.padding(horizontal = 4.dp),
                onSearch = { keyboard?.hide() },
                textFieldModifier = Modifier.focusRequester(focus),
                trailing =
                    if (search.query.isBlank() || (search.finding && search.count == 0)) {
                        null
                    } else {
                        {
                            val count =
                                if (search.count == 0) {
                                    stringResource(Res.string.chat_search_none)
                                } else {
                                    stringResource(Res.string.chat_search_position, search.position, search.count)
                                }
                            Text(
                                text = count,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier =
                                    Modifier.padding(end = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                    },
            )
        },
        actions = {
            CircleIconButton(
                painter = painterResource(Res.drawable.ic_keyboard_arrow_up),
                contentDescription = stringResource(Res.string.chat_search_older),
                onClick = onOlderClick,
                enabled = search.canGoOlder,
            )
            CircleIconButton(
                painter = painterResource(Res.drawable.ic_keyboard_arrow_down),
                contentDescription = stringResource(Res.string.chat_search_newer),
                onClick = onNewerClick,
                enabled = search.canGoNewer,
            )
        },
    )
}

/**
 * [text] with every occurrence of [query] (trimmed, case ignored) marked by [style]; [text] as it is when the query is
 * blank or absent.
 */
internal fun searchHighlighted(text: String, query: String?, style: SpanStyle): AnnotatedString {
    val needle = query?.trim().orEmpty()
    if (needle.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        var from = 0
        while (from < text.length) {
            val at = text.indexOf(needle, startIndex = from, ignoreCase = true)
            if (at < 0) break
            append(text, from, at)
            withStyle(style) { append(text, at, at + needle.length) }
            from = at + needle.length
        }
        if (from < text.length) append(text, from, text.length)
    }
}
