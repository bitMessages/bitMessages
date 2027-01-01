package com.yet1other.bit.ui.screens.call.start

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.yet1other.bit.feature.call.start.StartCallComponent
import com.yet1other.bit.ui.screens.call.question.CallQuestionSheet

/** What is in the way of a call, over the screen that starts it. Nothing shows while there is nothing to ask. */
@Composable
internal fun StartCallSheet(component: StartCallComponent?) {
    CallQuestionSheet(component?.let { key(it) { it.questionSlot.subscribeAsState().value.child?.instance } })
}
