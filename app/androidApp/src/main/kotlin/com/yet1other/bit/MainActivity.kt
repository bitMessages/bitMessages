package com.yet1other.bit

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.os.BundleCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.arkivanov.decompose.retainedComponent
import com.yet1other.bit.feature.call.main.CallComponent
import com.yet1other.bit.feature.root.launch.LaunchComponent
import com.yet1other.bit.feature.root.launch.launchComponent
import com.yet1other.bit.feature.root.link.AppLink
import com.yet1other.bit.feature.root.main.RootComponent
import com.yet1other.bit.ui.screens.root.launch.LaunchContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val app
        get() = application as BitMessageApplication

    private var launch: LaunchComponent? = null

    /** False while the launch has no graph ([AppStart]): only one screen, and nothing here may reach the graph. */
    private val ready
        get() = app.start is AppStart.Ready

    /** Between onStart and onStop, and whether [MeshServiceHost] counts it: that needs the graph. */
    private var started = false
    private var counted = false

    /** What was asked of the app before there is a tree to ask: the newest link or wipe shortcut. */
    private var waiting: Intent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // First of all, so that the launch runs while the activity is made.
        val launcher = app.launcher
        // It takes the activity from the splash theme to Theme.BitMessage, and stays until the launch has something to
        // show.
        installSplashScreen().setKeepOnScreenCondition { launch == null }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // No picture of a chat in the list of recent apps. Screenshots by the user still work.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)
        // An activity made again keeps its intent, which was answered already, unless the one before had to wait with
        // it.
        waiting =
            savedInstanceState?.let { BundleCompat.getParcelable(it, WAITING, Intent::class.java) }
                ?: intent?.takeIf { isNewLaunchRequest(restored = savedInstanceState != null, intentFlags = it.flags) }
        if (launcher.start.value !is AppStart.Opening) lifecycleScope.launch { launcher.askAgain() }
        // At once when the launch is over: a turn shows no empty frame.
        launcher.start.value.launch?.let(::makeTree)
        // Not the immediate dispatcher of the scope: it would draw the first screen inside the resumption of this
        // coroutine, where the texts of that screen,
        // which are read while the main thread waits, never arrive.
        lifecycleScope.launch(Dispatchers.Main) {
            // A later try opens the app, the user's or one that a start by the system made; a damaged database closes
            // it.
            launcher.start.collect { now -> now.launch?.let { launch?.show(it) ?: makeTree(it) } }
        }
        lifecycleScope.launch {
            launcher.start.first { it is AppStart.Ready }
            // Onboarding (C1) asks for Bluetooth; the mesh starts once there is an identity and the permission.
            app.graph.identityRepository
            if (started) countStarted() else app.meshService.openedOutOfSight()
            app.graph.settingsRepository.theme.collect(::keepNightMode)
        }
    }

    /**
     * The tree picks the screen (LaunchComponent): without a graph, the one that says why, and a recreated activity
     * lands on the same one. Retained across configuration changes; back presses reach the stack through its back
     * handler. LaunchComponent also drops a saved instance state from before a wipe: the system keeps one when the
     * process dies, or cannot start the activity again, during or after the wipe.
     *
     * It may come after onCreate, also in an activity that is stopped by then: saved state that nobody has taken is
     * saved again.
     */
    private fun makeTree(first: LaunchComponent.Start) {
        val asked = waiting
        waiting = null
        val startLink = asked?.let(::chatLink)
        val launch = retainedComponent { context -> launchComponent(context, first, startLink) }
        this.launch = launch
        setContent { LaunchContent(launch) }
        if (asked != null && startLink == null) handle(asked)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        waiting?.let { outState.putParcelable(WAITING, Intent(it.action, it.data)) }
    }

    override fun onStart() {
        super.onStart()
        started = true
        countStarted()
    }

    private fun countStarted() {
        if (!started || counted || !ready) return
        counted = true
        app.meshService.activityStarted()
    }

    override fun onStop() {
        started = false
        if (counted) app.meshService.activityStopped(isChangingConfigurations)
        counted = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (launch == null) waiting = intent else handle(intent)
    }

    /** A chat (ADR-057): a tap on a notification; from outside the app only in debug builds. */
    private fun chatLink(intent: Intent): AppLink? = intent.dataString?.let(AppLink::parse)

    /** What an intent asks of the app that is there. A link the app starts with goes into the tree instead. */
    private fun handle(intent: Intent) {
        // The "Emergency wipe" app shortcut (res/xml/shortcuts.xml): C11, over whatever the app shows.
        if (intent.action == ACTION_EMERGENCY_WIPE) {
            launch?.openWipe()
            return
        }
        // "Accept" of a call notification: the page of the call asks for the microphone if it has to.
        if (intent.action == AndroidCallNotifications.ACTION_ACCEPT) {
            if (ready && app.callNotifications.isAccept(intent)) launch?.call()?.onAcceptClicked()
            return
        }
        // The tree keeps it while the database is closed.
        val link = chatLink(intent)
        if (link != null) launch?.openLink(link) else if (ready) intent.dataString?.let(app.debugLinks)
    }

    /** The call between two people: only such one comes in. */
    private fun LaunchComponent.call(): CallComponent? {
        val root = (stack.value.active.instance as? LaunchComponent.Child.Main)?.root
        return (root?.callSlot?.value?.child?.instance as? RootComponent.CallChild.Private)?.component
    }

    private companion object {
        const val ACTION_EMERGENCY_WIPE = "com.yet1other.bit.action.EMERGENCY_WIPE"

        /** In the saved state of the activity. */
        const val WAITING = "waiting"
    }
}
