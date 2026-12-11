package com.yet1other.bit.data.live

import com.yet1other.bit.database.live.LiveDao
import com.yet1other.bit.database.setting.SettingDao
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * The "Live area history" setting (C10 Chats and media; architecture §6.4), one `setting` row. Not in the domain
 * yet: C10 cannot change it until `SettingsRepository` offers it, so it stays [ClearOnLeave].
 */
internal enum class LiveHistory(val value: String) {
    /** The history goes when you are in an area again after more than [LiveRetention.CLEAR_AFTER_OUT_MS] out of one. */
    ClearOnLeave("clear_on_leave"),

    /** Kept for one day, across areas. */
    OneDay("one_day"),
}

/**
 * The Live area retention (§6.4: "cleared on leaving the area, or after 1 day"). Every row older than one day goes,
 * with either choice: the sweep runs at start and every [SWEEP_EVERY_MS] while the app runs. With
 * [LiveHistory.ClearOnLeave] (the default, Ruslan 2026-12-11) the history also goes when you enter an area after
 * more than [CLEAR_AFTER_OUT_MS] out of one: BLE links drop often, and a short gap must not wipe it. The design keeps
 * it readable while you are out of the area ("You can read this history"), so it is not cleared at the moment you
 * leave.
 */
@Inject
internal class LiveRetention(
    private val live: LiveDao,
    private val settings: SettingDao,
) {
    val history: Flow<LiveHistory> = settings.value(KEY).map { value ->
        LiveHistory.entries.firstOrNull { it.value == value } ?: LiveHistory.ClearOnLeave
    }

    suspend fun setHistory(history: LiveHistory) = settings.put(KEY, history.value)

    /** Deletes the rows older than one day before [nowMs], and forgets the ids seen more than [SEEN_MS] ago. */
    suspend fun sweep(nowMs: Long) {
        live.deleteBefore(nowMs - KEEP_MS)
        live.forgetSeenBefore(nowMs - SEEN_MS)
    }

    /** The in-area count went from 0 to more at [nowMs], after being 0 since [outSinceMs]. */
    suspend fun onAreaEntered(outSinceMs: Long, nowMs: Long) {
        if (nowMs - outSinceMs <= CLEAR_AFTER_OUT_MS) return
        if (history.first() == LiveHistory.ClearOnLeave) live.deleteAll()
    }

    companion object {
        const val KEY = "live_history"
        const val KEEP_MS = 24L * 60 * 60 * 1000
        const val SWEEP_EVERY_MS = 6L * 60 * 60 * 1000

        /** Out of the area longer than this, and Clear on leave clears the history on the next area (Ruslan). */
        const val CLEAR_AFTER_OUT_MS = 5L * 60 * 1000

        /**
         * How long a Live message id stays seen, whatever the history setting: twice the mesh's ±15 min timestamp
         * window, so a replay inside the window is never shown again (review 2026-12-11 M3 1.2, finding 1). The
         * sweep runs every [SWEEP_EVERY_MS], so an id is kept at least this long, often longer.
         */
        const val SEEN_MS = 30L * 60 * 1000
    }
}
