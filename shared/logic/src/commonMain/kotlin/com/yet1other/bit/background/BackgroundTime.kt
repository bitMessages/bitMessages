package com.yet1other.bit.background

/** Time to run that the system lends an app off the screen (iOS: `beginBackgroundTask`). Main thread only. */
fun interface BackgroundTime {
    /**
     * Null when the system lends none. [onExpired]: the time is over, and [Loan.end] is due before it returns, or the
     * system ends the app.
     */
    fun borrow(onExpired: () -> Unit): Loan?

    /** Borrowed time. Every loan is ended, once. */
    fun interface Loan {
        fun end()
    }
}
