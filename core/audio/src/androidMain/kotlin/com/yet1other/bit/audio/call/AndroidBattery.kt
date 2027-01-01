package com.yet1other.bit.audio.call

import android.content.Context
import android.os.BatteryManager
import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.domain.call.Battery

internal class AndroidBattery(private val context: Context) : Battery {
    override fun isLow(): Boolean {
        val battery = context.getSystemService(BatteryManager::class.java) ?: return false
        // A phone without a battery reads as 0 or less.
        val percent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return !battery.isCharging && percent in 1 until CallLimits.HOST_BATTERY_PERCENT
    }
}
