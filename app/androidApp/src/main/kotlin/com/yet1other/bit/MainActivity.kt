package com.yet1other.bit

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.arkivanov.decompose.retainedComponent
import com.yet1other.bit.feature.root.RootComponent
import com.yet1other.bit.ui.App
import com.yet1other.bit.ui.DatabaseNewerApp
import com.yet1other.bit.ui.WipeUnfinishedApp

class MainActivity : ComponentActivity() {

    private val app get() = application as BitMessageApplication
    private var root: RootComponent? = null

    /** False when the launch has no graph ([AppStart]): only one screen, and nothing here may reach the graph. */
    private val ready get() = app.start is AppStart.Ready

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Without a graph: no Bluetooth, no root component, no mesh service, no deep links, and a recreated activity
        // lands on the same screen again.
        when (val start = app.start) {
            is AppStart.Ready -> showApp()
            is AppStart.WipeUnfinished -> {
                // Retained like the root. Back reaches C11, which ignores it; a finished retry restarts the process.
                val wipe = retainedComponent { context -> start.wipe(context) {} }
                setContent { WipeUnfinishedApp(wipe) }
            }
            AppStart.DatabaseNewer -> setContent { DatabaseNewerApp() }
        }
    }

    private fun showApp() {
        app.bluetooth.attach(this)

        // Retained across configuration changes; back presses reach the stack through its back handler.
        val root = retainedComponent { context -> app.graph.rootComponentFactory(context) }
        this.root = root
        setContent { App(root) }

        // Onboarding (C1) asks for Bluetooth; the mesh starts once there is an identity and the permission.
        app.graph.identityRepository
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        if (ready) app.meshService.activityStarted()
    }

    override fun onStop() {
        if (ready) app.meshService.activityStopped()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (ready) app.bluetooth.refresh() // back from the system settings
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (!ready) return
        // The "Emergency wipe" app shortcut (res/xml/shortcuts.xml): C11, over whatever the app shows.
        if (intent?.action == ACTION_EMERGENCY_WIPE) {
            root?.openWipe()
            return
        }
        intent?.dataString?.let(app.debugLinks)
    }

    private companion object {
        const val ACTION_EMERGENCY_WIPE = "com.yet1other.bit.action.EMERGENCY_WIPE"
    }
}
