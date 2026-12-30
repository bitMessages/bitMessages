package com.yet1other.bit.permissions

import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import com.yet1other.bit.domain.device.NotificationAccess
import dev.brewkits.grant.GrantFactory
import dev.brewkits.grant.SharedPreferencesGrantStore
import kotlinx.coroutines.MainScope

/**
 * The notification permission on Android, through Grant (ADR-056): asked for on Android 13+, off or on in the system
 * settings before it. Read again each time an activity of the app resumes. The app decides what the lock screen shows.
 */
fun androidNotificationAccess(application: Application): NotificationAccess {
    val manager = application.getSystemService(NotificationManager::class.java)
    val access =
        GrantNotificationAccess(
            grants = GrantFactory.create(application, SharedPreferencesGrantStore(application)),
            controlsLockScreenText = true,
            enabledInSystem = manager::areNotificationsEnabled,
            openSystemSettings = {
                application.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, application.packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            },
            scope = MainScope(),
        )
    application.registerActivityLifecycleCallbacks(OnResumed(access::refresh))
    return access
}
