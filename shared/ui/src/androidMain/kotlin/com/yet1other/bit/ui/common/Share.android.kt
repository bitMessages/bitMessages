package com.yet1other.bit.ui.common

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import java.io.File

@Composable
internal actual fun rememberShare(onEnded: (path: String) -> Unit): (path: String) -> Boolean {
    val context = LocalContext.current
    return { path ->
        try {
            val uri = context.sharedUri(path)
            val send =
                Intent(Intent.ACTION_SEND)
                    .setType(typeOf(path))
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // The right to read goes with the clip data through the chooser.
            send.clipData = ClipData.newRawUri(null, uri)
            context.startActivity(Intent.createChooser(send, null))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}

@Composable
internal actual fun LightSystemBarIcons() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val (status, navigation) = bars.isAppearanceLightStatusBars to bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = status
            bars.isAppearanceLightNavigationBars = navigation
        }
    }
}

/** Through the provider of the manifest, which serves the folders of what is shared and nothing else. */
internal fun Context.sharedUri(path: String): Uri = FileProvider.getUriForFile(this, "$packageName.files", File(path))

/**
 * By the ending. Never a wildcard: with one the system would offer a file without a known ending to every app, the
 * package installer too.
 */
internal fun typeOf(name: String): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        ?: "application/octet-stream"
