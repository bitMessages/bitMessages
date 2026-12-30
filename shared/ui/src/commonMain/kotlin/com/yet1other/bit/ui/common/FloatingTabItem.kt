package com.yet1other.bit.ui.common

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.contentDescription

/**
 * One tab of the [FloatingTabBar]. [label] is the name in the bubble; [contentDescription] is what a screen reader says
 * (the name, plus the failed count for Outbox). [badge] draws at the icon's top end and is not read out: put its
 * meaning in [contentDescription].
 */
@Immutable
internal class FloatingTabItem(
    val label: String,
    val contentDescription: String,
    val motion: TabIconMotion,
    val outline: Painter?,
    val filled: Painter?,
    val badge: (@Composable BoxScope.() -> Unit)? = null,
)
