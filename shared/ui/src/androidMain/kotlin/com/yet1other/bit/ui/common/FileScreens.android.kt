package com.yet1other.bit.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.chat.files.FilePlace
import com.yet1other.bit.feature.chat.sendfile.FileCopy
import com.yet1other.bit.feature.chat.sendfile.PickedFile

@Composable
internal actual fun rememberFilePicker(onPicked: (PickedFile) -> Unit): () -> Unit {
    val resolver = LocalContext.current.applicationContext.contentResolver
    // The activity may be made again while the picker is open.
    var picking by rememberSaveable { mutableStateOf(false) }
    val launcher =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            picking = false
            if (uri != null) onPicked(UriFile(resolver, uri))
        }
    return open@{
        // A second tap while the picker comes up would open two.
        if (picking) return@open
        picking = true
        try {
            launcher.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            picking = false
            onPicked(PickedFile { FileCopy.Unreadable })
        }
    }
}

@Composable
internal actual fun rememberFileOpener(): (path: String) -> Boolean {
    val context = LocalContext.current
    return { path ->
        try {
            val view =
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(context.sharedUri(path), typeOf(path))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(view)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            // An app that says it can, and lets nobody in.
            false
        }
    }
}

@Composable
internal actual fun rememberFileSaver(
    onChosen: (MessageKey, FilePlace) -> Unit,
): (key: MessageKey, path: String, name: String) -> Unit {
    val resolver = LocalContext.current.applicationContext.contentResolver
    // The message, not the path: the copy may be gone when the user has chosen, or the app was made again.
    var saving by rememberSaveable { mutableStateOf<String?>(null) }
    val launcher =
        rememberLauncherForActivityResult(CreateNamed) { uri ->
            val key = saving
            saving = null
            if (uri != null && key != null) onChosen(MessageKey(key), UriPlace(resolver, uri))
        }
    return open@{ key, _, name ->
        if (saving != null) return@open
        saving = key.value
        try {
            launcher.launch(name)
        } catch (_: ActivityNotFoundException) {
            saving = null
            onChosen(key) { false }
        }
    }
}

/** [CreateDocument] with the type of the name it is given. */
private object CreateNamed : ActivityResultContract<String, Uri?>() {
    override fun createIntent(context: Context, input: String): Intent =
        CreateDocument(typeOf(input)).createIntent(context, input)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        CreateDocument("*/*").parseResult(resultCode, intent)
}
