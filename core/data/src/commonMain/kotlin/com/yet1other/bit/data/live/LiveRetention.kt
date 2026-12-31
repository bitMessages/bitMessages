package com.yet1other.bit.data.live

import com.yet1other.bit.database.live.LiveDao
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.domain.settings.model.LiveHistory
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** How [LiveHistory] is stored in its `setting` row ([LiveRetention.KEY]). The values never change. */
internal val LiveHistory.value: String
    get() =
        when (this) {
            LiveHistory.ClearOnLeave -> "clear_on_leave"
            LiveHistory.OneDay -> "one_day"
        }

/** A stored value back to its choice; no row, or a value this version does not know, is [LiveHistory.ClearOnLeave]. */
internal fun liveHistoryOf(value: String?): LiveHistory =
    LiveHistory.entries.firstOrNull { it.value == value } ?: LiveHistory.ClearOnLeave

/**
 * The Live area retention (§6.4: "cleared on leaving the area, or after 1 day"). Every row older than one day goes,
 * with either choice: the sweep runs at start and every [SWEEP_EVERY_MS] while the app runs. With
 * [LiveHistory.ClearOnLeave] (the default, Ruslan 2026-12-11) the history also goes when you enter an area after more
 * than [CLEAR_AFTER_OUT_MS] out of one: BLE links drop often, and a short gap must not wipe it. The design keeps it
 * readable while you are out of the area ("You can read this history"), so it is not cleared at the moment you leave.
 * Your messages that nobody took are not cleared with it: Send again is for the moment somebody comes near (ADR-046
 * §7). The one-day rule removes them too. How long the phone was out comes from two persisted marks, never from the
 * history itself (a quiet area has no new rows): when the count fell to 0 ([markLeft]) and the last time it was known
 * to be above 0 ([markInArea], written at most every [IN_AREA_MARK_EVERY_MS]). After a restart the phone is out of the
 * area until links come back, so the newer of the two marks is when it was last known in the area.
 */
@Inject
internal class LiveRetention(
    private val live: LiveDao,
    private val settings: SettingDao,
) {
    val history: Flow<LiveHistory> = settings.value(KEY).map(::liveHistoryOf)

    suspend fun setHistory(history: LiveHistory) = settings.put(KEY, history.value)

    /** Deletes the rows older than one day before [nowMs], and forgets the ids seen more than [SEEN_MS] ago. */
    suspend fun sweep(nowMs: Long) {
        live.deleteBefore(nowMs - KEEP_MS)
        live.forgetSeenBefore(nowMs - SEEN_MS)
    }

    /** The in-area count fell to 0 at [nowMs]. */
    suspend fun markLeft(nowMs: Long) = settings.put(LEFT_AT, nowMs.toString())

    /** The in-area count is above 0 at [nowMs]. */
    suspend fun markInArea(nowMs: Long) = settings.put(IN_AREA_AT, nowMs.toString())

    /**
     * The in-area count went from 0 to more at [nowMs]: clears the history with [LiveHistory.ClearOnLeave] when the
     * phone was out for more than [CLEAR_AFTER_OUT_MS]. With no mark at all nothing is known, and nothing is cleared.
     */
    suspend fun onAreaEntered(nowMs: Long) {
        val outSince = listOfNotNull(mark(LEFT_AT), mark(IN_AREA_AT)).maxOrNull() ?: return
        if (nowMs - outSince <= CLEAR_AFTER_OUT_MS) return
        if (history.first() == LiveHistory.ClearOnLeave) live.clearHistory()
    }

    private suspend fun mark(key: String): Long? = settings.value(key).first()?.toLongOrNull()

    companion object {
        const val KEY = "live_history"
        const val LEFT_AT = "live_left_at"
        const val IN_AREA_AT = "live_in_area_at"

        /** While in an area, the "still in the area" mark is written at most this often. */
        const val IN_AREA_MARK_EVERY_MS = 60L * 1000
        const val KEEP_MS = 24L * 60 * 60 * 1000
        const val SWEEP_EVERY_MS = 6L * 60 * 60 * 1000

        /** Out of the area longer than this, and Clear on leave clears the history on the next area (Ruslan). */
        const val CLEAR_AFTER_OUT_MS = 5L * 60 * 1000

        /**
         * How long a Live message id stays seen, whatever the history setting: twice the mesh's ±15 min timestamp
         * window, so a replay inside the window is never shown again (review 2026-12-11 M3 1.2, finding 1). The sweep
         * runs every [SWEEP_EVERY_MS], so an id is kept at least this long, often longer.
         */
        const val SEEN_MS = 30L * 60 * 1000
    }
}
