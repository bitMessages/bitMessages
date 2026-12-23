package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable

private val none = OtherWindows { }

@Composable
internal actual fun rememberOtherWindows(): OtherWindows = none
