package com.yet1other.bit.ui.common

import androidx.compose.runtime.Composable
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.chat.files.FilePlace
import com.yet1other.bit.feature.chat.sendfile.PickedFile

/**
 * Opens the system's file picker for one file: the storage access framework, UIDocumentPicker on iOS. Neither needs a
 * permission, and the app sees only what was picked. [onPicked] is not called when it was cancelled.
 */
@Composable internal expect fun rememberFilePicker(onPicked: (PickedFile) -> Unit): () -> Unit

/** Shows the file at a path with a viewer of the phone (Quick Look on iOS). False when there is none for it. */
@Composable internal expect fun rememberFileOpener(): (path: String) -> Boolean

/** Asks where the file of a message goes; [onChosen] is not called when that was cancelled. */
@Composable
internal expect fun rememberFileSaver(
    onChosen: (MessageKey, FilePlace) -> Unit,
): (key: MessageKey, path: String, name: String) -> Unit
