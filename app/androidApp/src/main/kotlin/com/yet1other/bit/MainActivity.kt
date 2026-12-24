package com.yet1other.bit

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.arkivanov.decompose.retainedComponent
import com.yet1other.bit.feature.root.launch.LaunchComponent
import com.yet1other.bit.feature.root.launch.launchComponent
import com.yet1other.bit.feature.root.link.AppLink
import com.yet1other.bit.ui.screens.root.launch.LaunchContent
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val app get() = application as BitMessageApplication
    private var launch: LaunchComponent? = null

    /** False when the launch has no graph ([AppStart]): only one screen, and nothing here may reach the graph. */
    private val ready get() = app.start is AppStart.Ready

    override fun onCreate(savedInstanceState: Bundle?) {
        // First: it takes the activity from the splash theme to Theme.BitMessage.
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The tree picks the screen (LaunchComponent): without a graph, C11 alone or the newer-database screen, and a
        // recreated activity lands on the same one. Retained across configuration changes; back presses reach the
        // stack through its back handler. LaunchComponent also drops a saved instance state from before a wipe: the
        // system keeps one when the process dies, or cannot start the activity again, during or after the wipe.
        // An activity made again keeps its intent, which was answered already.
        val asked = intent?.takeIf { isNewLaunchRequest(restored = savedInstanceState != null, intentFlags = it.flags) }
        val startLink = asked?.let(::chatLink)
        val launch = retainedComponent { context -> launchComponent(context, app.start.launch, startLink) }
        this.launch = launch
        setContent { LaunchContent(launch) }
        if (!ready) return

        // Onboarding (C1) asks for Bluetooth; the mesh starts once there is an identity and the permission.
        app.graph.identityRepository
        lifecycleScope.launch { app.graph.settingsRepository.theme.collect(::keepNightMode) }
        if (asked != null && startLink == null) handle(asked)
    }

    override fun onStart() {
        super.onStart()
        if (ready) app.meshService.activityStarted()
    }

    override fun onStop() {
        if (ready) app.meshService.activityStopped(isChangingConfigurations)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** A chat (ADR-057): a tap on a notification; from outside the app only in debug builds. */
    private fun chatLink(intent: Intent): AppLink? = intent.dataString?.let(AppLink::parse)

    /** What an intent asks of the app that is there. A link the app starts with goes into the tree instead. */
    private fun handle(intent: Intent) {
        if (!ready) return
        // The "Emergency wipe" app shortcut (res/xml/shortcuts.xml): C11, over whatever the app shows.
        if (intent.action == ACTION_EMERGENCY_WIPE) {
            launch?.openWipe()
            return
        }
        val link = chatLink(intent)
        if (link != null) launch?.openLink(link) else intent.dataString?.let(app.debugLinks)
    }

    private companion object {
        const val ACTION_EMERGENCY_WIPE = "com.yet1other.bit.action.EMERGENCY_WIPE"
    }
}
