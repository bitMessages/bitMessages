package com.yet1other.bit.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle

/** [text] with what a search found in it ([mark]) on the tertiary container. A mark outside the text draws none. */
@Composable
internal fun markedText(text: String, mark: IntRange?): AnnotatedString {
    if (mark == null || mark.isEmpty() || mark.first < 0 || mark.last >= text.length) return AnnotatedString(text)
    val colors = MaterialTheme.colorScheme
    val style = SpanStyle(background = colors.tertiaryContainer, color = colors.onTertiaryContainer)
    return AnnotatedString(text, listOf(AnnotatedString.Range(style, mark.first, mark.last + 1)))
}
