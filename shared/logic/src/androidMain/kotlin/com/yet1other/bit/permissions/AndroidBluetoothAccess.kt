package com.yet1other.bit.permissions

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import com.yet1other.bit.domain.device.BluetoothAccess
import dev.brewkits.grant.AppGrant
import dev.brewkits.grant.GrantFactory
import dev.brewkits.grant.GrantStore
import dev.brewkits.grant.ServiceFactory
import dev.brewkits.grant.SharedPreferencesGrantStore
import kotlinx.coroutines.MainScope

/**
 * Bluetooth access on Android, through Grant (ADR-056): "Nearby devices" on Android 12+, fine location plus location
 * services on Android 10 and 11. Grant asks from its own transparent activity, so nothing has to be attached to
 * MainActivity; the state is read again each time an activity of the app resumes (back from the system settings).
 */
fun androidBluetoothAccess(application: Application): BluetoothAccess {
    val store = SharedPreferencesGrantStore(application).also { carryOverAsked(application, it) }
    ServiceFactory.init(application)
    val access = GrantBluetoothAccess(
        grants = GrantFactory.create(application, store),
        services = ServiceFactory.createServiceManager(),
        needsLocationServices = Build.VERSION.SDK_INT < Build.VERSION_CODES.S,
        scope = MainScope(),
    )
    application.registerActivityLifecycleCallbacks(OnResumed(access::refresh))
    return access
}

/**
 * Before Grant the app kept its own "asked" flag. Without it a refusal for good would read as never asked once, after
 * the update, and the screens would offer a dialog the system no longer shows; so it moves into Grant's request
 * history, and the old file goes.
 */
private fun carryOverAsked(context: Context, store: GrantStore) {
    val old = context.getSharedPreferences(OLD_PREFS, Context.MODE_PRIVATE)
    if (old.getBoolean(OLD_ASKED, false)) {
        store.setRequested(AppGrant.BLUETOOTH)
        store.setRequested(AppGrant.BLUETOOTH_ADVERTISE)
    }
    if (old.contains(OLD_ASKED)) context.deleteSharedPreferences(OLD_PREFS)
}

private const val OLD_PREFS = "bluetooth_access"
private const val OLD_ASKED = "asked"

private class OnResumed(private val block: () -> Unit) : Application.ActivityLifecycleCallbacks {
    override fun onActivityResumed(activity: Activity) = block()
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
