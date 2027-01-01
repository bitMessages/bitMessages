package com.yet1other.bit.audio.call

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.domain.call.Battery
import platform.UIKit.UIDevice
import platform.UIKit.UIDeviceBatteryState

internal class NativeBattery : Battery {
    override fun isLow(): Boolean {
        val device = UIDevice.currentDevice
        device.batteryMonitoringEnabled = true
        // The simulator knows nothing of a battery.
        return device.batteryState == UIDeviceBatteryState.UIDeviceBatteryStateUnplugged &&
            device.batteryLevel * 100 < CallLimits.HOST_BATTERY_PERCENT
    }
}
