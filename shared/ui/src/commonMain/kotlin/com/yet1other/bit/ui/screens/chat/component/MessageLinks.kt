package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import com.yet1other.bit.feature.chat.main.ChatComponent.Body

/**
 * The links of one message and where they are drawn: a tap on one is the text's own ([LinkAnnotation]), a long press is
 * the bubble's, which asks here what is under the finger.
 */
@Stable
internal class MessageLinks(val found: List<MessageLink>) {
    var layout: TextLayoutResult? = null
    var place: LayoutCoordinates? = null

    /** The link under [point], a point in [bubble]'s coordinates. */
    fun at(bubble: LayoutCoordinates?, point: Offset): MessageLink? {
        val layout = layout ?: return null
        val text = place?.takeIf { it.isAttached } ?: return null
        if (bubble == null || !bubble.isAttached) return null
        val inText = text.localPositionOf(bubble, point)
        return found.firstOrNull { link -> link.range.any { inText in layout.getBoundingBox(it) } }
    }
}

/** Null when [body] has no links. */
@Composable
internal fun rememberMessageLinks(body: Body): MessageLinks? =
    remember(body) {
        body
            .takeUnless { it is Body.Text && it.bigEmoji.isNotEmpty() }
            ?.words
            ?.let { findLinks(it) }
            ?.takeIf { it.isNotEmpty() }
            ?.let(::MessageLinks)
    }

/** This text with [links] opening on tap, drawn in [styles]. */
internal fun AnnotatedString.withLinks(links: List<MessageLink>, styles: TextLinkStyles): AnnotatedString {
    if (links.isEmpty()) return this
    return buildAnnotatedString {
        append(this@withLinks)
        links.forEach { addLink(LinkAnnotation.Url(it.url, styles), it.range.first, it.range.last + 1) }
    }
}

/** Opens [url] as a tap on the link does: without an app for it nothing happens. */
internal fun UriHandler.open(url: String) {
    try {
        openUri(url)
    } catch (_: IllegalArgumentException) {
        // No app for it, as with a phone number on a tablet.
    }
}
