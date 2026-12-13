package com.yet1other.bit

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.arkivanov.decompose.retainedComponent
import com.yet1other.bit.ui.App
import com.yet1other.bit.ui.DatabaseNewerApp

class MainActivity : ComponentActivity() {

    private val app get() = application as BitMessageApplication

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
        intent?.dataString?.let(app.debugLinks)
    }
}
