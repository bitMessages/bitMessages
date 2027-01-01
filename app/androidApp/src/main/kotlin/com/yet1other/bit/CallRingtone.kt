package com.yet1other.bit

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import com.yet1other.bit.notifications.call.CallRinger

/** The ringtone of the phone, over and over. Silent mode and Do not disturb hold for it as for a phone call. */
internal class CallRingtone(private val context: Context) : CallRinger {
    private var ringing: Ringtone? = null

    override fun start() {
        stop()
        ringing =
            RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.apply {
                audioAttributes =
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                isLooping = true
                play()
            }
    }

    override fun stop() {
        ringing?.stop()
        ringing = null
    }
}
