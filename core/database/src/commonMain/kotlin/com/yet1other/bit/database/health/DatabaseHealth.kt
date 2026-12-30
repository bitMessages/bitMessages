package com.yet1other.bit.database.health

import com.yet1other.bit.common.Log
import com.yet1other.bit.database.failure.databaseCode
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Tells a damaged `app.db` from a fault that passes (ADR-006). A query that meets a damaged page would be asked again
 * for ever, and the user would see a list that stays empty.
 *
 * One for each database that is opened, beside its gate, which calls [damageSeen] for each error of that kind. Only
 * then a [check] runs, one at a time. [isDamaged] becomes true once and stays: the app then stops the mesh, seals the
 * gate and shows the screen. Nothing here writes, deletes or repairs. [scope] ends with the app over this database,
 * also for a wipe, and a check that runs ends with it.
 */
class DatabaseHealth(scope: CoroutineScope, private val check: DatabaseCheck, time: TimeSource = TimeSource.Monotonic) {

    private val mutableDamaged = MutableStateFlow(false)
    val isDamaged: StateFlow<Boolean> = mutableDamaged.asStateFlow()

    /** One place is enough: many errors ask for one check. */
    private val asked = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            var fine = 0
            var firstFine = time.markNow()
            for (ask in asked) {
                val condition = condition()
                Log.w(TAG, "a damaged page was read; the check of the file says $condition")
                if (condition == FileCondition.Whole) {
                    if (fine == 0 || firstFine.elapsedNow() > TOGETHER) {
                        fine = 0
                        firstFine = time.markNow()
                    }
                    fine++
                }
                // A file that is fine each time and gives the error each time is of no use either. Single faults that
                // passed, days apart, are not that.
                if (condition == FileCondition.Damaged || fine == ROUNDS) break
                delay(PAUSE_MILLIS)
                // Errors from before and during the check. A list that still cannot be read asks again.
                asked.tryReceive()
            }
            mutableDamaged.value = true
        }
    }

    /** From any thread; waits for nothing. */
    fun damageSeen() {
        asked.trySend(Unit)
    }

    private suspend fun condition(): FileCondition =
        try {
            check.readTwice()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "the check of the database failed: ${e.databaseCode()}")
            FileCondition.Unknown
        }

    private companion object {
        const val TAG = "Database"

        /** Checks that find nothing, with no more than [TOGETHER] from the first to the last. */
        const val ROUNDS = 3

        /**
         * A list that cannot be read is asked for again at least once a minute, and a check takes seconds, so three of
         * them need much less.
         */
        val TOGETHER = 10.minutes

        /** Between two checks, so that the phone does not read the file all the time. */
        const val PAUSE_MILLIS = 10_000L
    }
}

/** Whether [this] is what a damaged page gives. */
internal fun Throwable.isDamage(): Boolean = this is Exception && isDamage(databaseCode())
