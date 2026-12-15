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

class MainActivity : ComponentActivity() {

    private val app get() = application as BitMessageApplication
    private var root: RootComponent? = null

    /** The database was saved by a newer build: only its screen, and nothing that reaches the graph (package A). */
    private val databaseNewer get() = app.start == AppStart.DatabaseNewer

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (databaseNewer) {
            // No Bluetooth, no root component, no mesh service, no deep links. A recreated activity lands here again.
            setContent { DatabaseNewerApp() }
            return
        }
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
        if (!databaseNewer) app.meshService.activityStarted()
    }

    override fun onStop() {
        if (!databaseNewer) app.meshService.activityStopped()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (!databaseNewer) app.bluetooth.refresh() // back from the system settings
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        if (databaseNewer) return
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
