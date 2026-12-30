package com.yet1other.bit.ui.common

import androidx.compose.ui.input.pointer.PointerEvent

internal actual val PointerEvent.isThroughAnotherWindow: Boolean
    get() = false
