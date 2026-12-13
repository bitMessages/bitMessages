package com.yet1other.bit

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.arkivanov.decompose.retainedComponent
import com.yet1other.bit.ui.App

class MainActivity : ComponentActivity() {

    private val app get() = application as BitMessageApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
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
        app.meshService.activityStarted()
    }

    override fun onStop() {
        app.meshService.activityStopped()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        app.bluetooth.refresh() // back from the system settings
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        intent?.dataString?.let(app.debugLinks)
    }
}
