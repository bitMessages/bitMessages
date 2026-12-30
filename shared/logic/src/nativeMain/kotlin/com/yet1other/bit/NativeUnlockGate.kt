package com.yet1other.bit

import com.yet1other.bit.database.driver.nativeDatabaseLocked

/**
 * The gate of an Apple app: [create] runs once its database can be opened. [protectedDataAvailable] is UIKit's answer.
 */
fun nativeUnlockGate(protectedDataAvailable: () -> Boolean, create: () -> AppRoot): UnlockGate<AppRoot> =
    UnlockGate(locked = { nativeDatabaseLocked(protectedDataAvailable) }, create = create)
