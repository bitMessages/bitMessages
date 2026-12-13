package com.yet1other.bit.transport

import com.yet1other.bit.transport.link.LinkBudget
import kotlinx.coroutines.flow.StateFlow

/** The profile in force now; it follows the battery mode, the app state and the battery level (architecture §8.6). */
interface PowerProfiles {
    val current: StateFlow<PowerProfile>
}

/**
 * How much radio time the phone spends (architecture §8.6). The battery modes are the last step of M3 phase 3; until
 * then the app runs [ALWAYS_ON].
 *
 * Nothing above the radio may assume that the phone always scans or advertises: a neighbor may be noticed only after
 * [longestScanGapMs], and every timeout about other phones must hold for the slowest profile, because a peer's
 * profile is not on the wire ([SLOWEST_ANNOUNCE_INTERVAL_MS]).
 */
data class PowerProfile(
    val scan: DutyCycle,
    val scanPower: RadioPower,
    val advertisePower: RadioPower,
    /** Our ANNOUNCE on every Ready link this often. */
    val announceIntervalMs: Long,
    /** The most links this profile keeps. The app still opens one as central (m3-phase3-plan, decision 2). */
    val links: LinkBudget,
) {
    val longestScanGapMs: Long get() = scan.offMs

    companion object {
        /** The longest announce interval of any profile (Saver): a peer that is only heard less often is not gone. */
        const val SLOWEST_ANNOUNCE_INTERVAL_MS = 60_000L

        /** What the app does today: constant scan and advertising at low latency, 15 s announces, one link as central. */
        val ALWAYS_ON = PowerProfile(
            scan = DutyCycle.Constant,
            scanPower = RadioPower.LowLatency,
            advertisePower = RadioPower.LowLatency,
            announceIntervalMs = 15_000L,
            links = LinkBudget(),
        )
    }
}

/** On for [onMs], then off for [offMs]; [offMs] 0 is constant. */
data class DutyCycle(val onMs: Long, val offMs: Long) {
    init {
        require(onMs > 0 && offMs >= 0) { "duty cycle" }
    }

    companion object {
        val Constant = DutyCycle(onMs = 1L, offMs = 0L)
    }
}

/** Android's scan and advertise modes. iOS sets its own intervals and ignores it. */
enum class RadioPower { LowLatency, Balanced, LowPower }
