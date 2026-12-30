package com.yet1other.bit.di

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.yet1other.bit.feature.tab.settings.AppLanguage
import dev.zacsweers.metro.Inject

/**
 * Android 13 and later: the page offers the languages of the app's locales_config.xml. A phone maker can leave the page
 * out; then the app's own page opens.
 */
@Inject
internal class AndroidAppLanguage(private val context: Context) : AppLanguage {
    override val isChoosable: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    override fun open() {
        if (!isChoosable) return
        try {
            start(Settings.ACTION_APP_LOCALE_SETTINGS)
        } catch (_: ActivityNotFoundException) {
            start(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        }
    }

    private fun start(action: String) =
        context.startActivity(
            Intent(action, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
}
