package com.yet1other.bit.background

import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskInvalid

/** UIKit's background task. The system decides how long it lasts, usually about 30 s for the whole app. */
internal class IosBackgroundTime : BackgroundTime {
    override fun borrow(onExpired: () -> Unit): BackgroundTime.Loan? {
        val app = UIApplication.sharedApplication
        val task = app.beginBackgroundTaskWithName("Deliver messages", expirationHandler = onExpired)
        if (task == UIBackgroundTaskInvalid) return null
        return BackgroundTime.Loan { app.endBackgroundTask(task) }
    }
}
