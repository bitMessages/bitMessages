package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import com.yet1other.bit.feature.chat.photos.PickedPhoto

/**
 * Opens the system's photo picker for up to [most] pictures: Android's photo picker, PHPicker on iOS. Neither needs a
 * permission, and the app sees only what was picked. [onPicked] gets nothing when it was cancelled; where the system
 * cannot hold to [most], it gets more.
 */
@Composable internal expect fun rememberPhotoPicker(most: Int, onPicked: (List<PickedPhoto>) -> Unit): () -> Unit
