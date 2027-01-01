package com.yet1other.bit

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * The buttons of the call notifications. Not exported: only our own pending intents reach it, by class name. They work
 * on a locked phone: each makes this phone quieter, or turns on the microphone of a call that its owner is in.
 */
internal class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as BitMessageApplication
        // No call is older than the process, and a process without a graph has none.
        if (app.start !is AppStart.Ready) return
        when (intent.action) {
            HANG_UP -> app.graph.callRepository.hangUp()
            MUTE -> app.graph.callRepository.mute(true)
            UNMUTE -> app.graph.callRepository.mute(false)
        }
    }

    companion object {
        private const val HANG_UP = "com.yet1other.bit.action.CALL_HANG_UP"
        private const val MUTE = "com.yet1other.bit.action.CALL_MUTE"
        private const val UNMUTE = "com.yet1other.bit.action.CALL_UNMUTE"

        /** Declines or ends, whichever the call has now. */
        fun hangUp(context: Context): PendingIntent = act(context, HANG_UP)

        fun mute(context: Context, on: Boolean): PendingIntent = act(context, if (on) MUTE else UNMUTE)

        private fun act(context: Context, action: String): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, CallActionReceiver::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
